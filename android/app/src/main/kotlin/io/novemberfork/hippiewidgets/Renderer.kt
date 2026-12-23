package io.novemberfork.hippiewidgets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import io.novemberfork.hippiewidgets.core.Background
import io.novemberfork.hippiewidgets.core.Bar
import io.novemberfork.hippiewidgets.core.Box
import io.novemberfork.hippiewidgets.core.LabelMode
import io.novemberfork.hippiewidgets.core.LineKind
import io.novemberfork.hippiewidgets.core.Marker
import io.novemberfork.hippiewidgets.core.QUIET
import io.novemberfork.hippiewidgets.core.Showing
import io.novemberfork.hippiewidgets.core.Sky
import io.novemberfork.hippiewidgets.core.Snapshot
import io.novemberfork.hippiewidgets.core.Steps
import io.novemberfork.hippiewidgets.core.Tag
import io.novemberfork.hippiewidgets.core.ThemeColors
import io.novemberfork.hippiewidgets.core.dots
import io.novemberfork.hippiewidgets.core.layersAt
import io.novemberfork.hippiewidgets.core.placeWave
import io.novemberfork.hippiewidgets.core.roomy
import io.novemberfork.hippiewidgets.core.season
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws the whole card into a bitmap: the place line with the ☀ ☾ ◔ switch,
 * the wave with its labels, and the line under it. A port of the Omarchy
 * plugin's HorizonChart.qml, in one ink on paper, which suits a reflective
 * screen like the DC-1's. The paper can be see-through (Style.kt); the ink
 * then carries a soft shadow to stay readable on the wallpaper. The header's sizes match res/layout/widget.xml,
 * whose tap areas sit over this picture.
 */
object Renderer {
    const val HEADER_DP = 40f
    const val TOGGLE_DP = 36f
    const val RIGHT_DP = 10f
    private const val SIDE_DP = 16f
    private const val PLOT_INSET_DP = 8f

    /** `halo` is the soft shadow behind text on a see-through card. */
    class Ink(val ink: Int, val paper: Int, val theme: ThemeColors? = null, val halo: Int = paper)

    val LIGHT = Ink(0xFF111111.toInt(), 0xFFFFFFFF.toInt())
    val DARK = Ink(0xFFEEEEEE.toInt(), 0xFF111111.toInt())

    fun draw(
        snapshot: Snapshot,
        title: String,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        scaledDensity: Float,
        ink: Ink,
        showing: Showing,
        message: String? = null,
        face: Drawable? = null,
    ): Bitmap {
        val style = showing.look.style
        val w = max(1, widthPx)
        val h = max(1, heightPx)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        fun dp(v: Float) = v * density
        fun sp(v: Float) = v * scaledDensity

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun tint(color: Int, a: Float) = (color and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
        if (style.background.opacity > 0f) {
            paint.color = tint(ink.paper, style.background.opacity)
            c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), dp(16f), dp(16f), paint)
        }

        val seeThrough = style.background != Background.SOLID
        fun withAlpha(a: Float) = tint(ink.ink, a)
        // Quiet text needs more ink when the wallpaper is behind it.
        fun quiet(a: Float) = withAlpha(if (ink.theme != null) max(a, QUIET.toFloat()) else if (seeThrough) a + 0.18f else a)
        val shadow: (Paint) -> Unit = { p ->
            if (seeThrough) p.setShadowLayer(dp(2.5f), 0f, dp(0.5f), tint(ink.halo, 0.45f))
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(style.font.family, Typeface.NORMAL)
            textSize = sp(style.size.sp)
        }
        shadow(text)

        // The place line: the name in spaced capitals, and the switch.
        val headerH = dp(HEADER_DP)
        text.color = quiet(0.62f)
        text.letterSpacing = 0.08f
        val titleY = headerH / 2 - (text.ascent() + text.descent()) / 2
        val iconsLeft = w - dp(RIGHT_DP) - showing.buttons.size * dp(TOGGLE_DP)
        val titleRoom = iconsLeft - dp(SIDE_DP) - dp(8f)
        // Three buttons leave a narrow card little room for a name.
        if (showing.buttons.size > 2) while (text.measureText(title) > titleRoom && text.textSize > sp(style.size.sp) * 0.8f) {
            text.textSize -= sp(style.size.sp) * 0.02f
        }
        c.drawText(ellipsize(title, text, titleRoom), dp(SIDE_DP), titleY, text)
        text.textSize = sp(style.size.sp)
        text.letterSpacing = 0f
        showing.buttons.forEachIndexed { i, sky ->
            val x = iconsLeft + dp(TOGGLE_DP) * (i + 0.5f)
            val color = withAlpha(if (sky == showing.sky) 0.9f else 0.3f)
            when (sky) {
                Sky.SUN -> drawSun(c, x, headerH / 2, dp(5f), color, dp(1.5f))
                Sky.MOON -> drawMoon(c, x, headerH / 2, dp(6f), color)
                Sky.SEASONS -> drawSeasons(c, x, headerH / 2, dp(6f), color, dp(1.5f))
            }
        }

        // The line under the wave. Turning it off leaves the messages, which
        // say what to do when there is no wave.
        val lineH = text.descent() - text.ascent()
        val lineTop = h - dp(14f) - lineH
        val setting = showing.look.of(showing.sky)
        val time = if (setting.time) snapshot.time else ""
        val fact = if (setting.fact) snapshot.fact else ""
        var bottomText = message ?: listOf(time, fact).filter { it.isNotEmpty() }.joinToString(" · ")
        // A year without its labels still reads on a very short card.
        val leastPlot = dp(if (snapshot.outside) 14f else 30f)
        // On a shorter one there's room for the wave or the line, not both.
        if (message == null && snapshot.hasCurve && lineTop - dp(6f) - headerH <= leastPlot) bottomText = ""
        if (bottomText.isNotEmpty()) {
            text.color = quiet(0.72f)
            // Shrink a little before cutting the end off, on the same baseline.
            // Letter widths snap to whole pixels, so step and measure.
            val baseline = lineTop - text.ascent()
            val full = text.textSize
            val room = w - 2 * dp(SIDE_DP)
            fun shrink() {
                text.textSize = full
                while (text.measureText(bottomText) > room && text.textSize > full * 0.8f) text.textSize -= full * 0.02f
            }
            shrink()
            // The fact alone beats both with the end cut off.
            if (message == null && fact.isNotEmpty() && text.measureText(bottomText) > room) {
                bottomText = fact
                shrink()
            }
            c.drawText(ellipsize(bottomText, text, room), dp(SIDE_DP), baseline, text)
            text.textSize = full
        }

        // The wave, between the header and the line, or the card's edge.
        val plotBottom = if (bottomText.isNotEmpty()) lineTop - dp(6f) else h - dp(PLOT_INSET_DP)
        val plot = RectF(dp(PLOT_INSET_DP), headerH, w - dp(PLOT_INSET_DP), plotBottom)
        // Between a face's rays the card shows, not the wave. A see-through
        // card has no colour to do that with.
        val behindFace = if (seeThrough) null else ink.paper
        if (snapshot.hasCurve && plot.height() > leastPlot) {
            val fade = if (!style.fades) emptyList() else {
                // Without a theme, the line is the text's colour.
                // Not `ink.theme`, which can have the time's colours in it already.
                val own = style.colors?.takeIf { it.stripes.isNotEmpty() || it.line != it.ink } ?: ThemeColors(ink.paper.toLong(), ink.ink.toLong())
                snapshot.tones.map { own.layersAt(it, ink.halo) }
            }
            drawPlot(c, plot, snapshot, text, ::withAlpha, ::quiet, shadow, style.shaded, style.line == LineKind.DOTTED, fade, density, ink.theme, face, behindFace)
        }
        snapshot.steps?.let { drawSteps(c, plot, it, snapshot.bar, style.line == LineKind.DOTTED, text, ::withAlpha, ::quiet, shadow, density, ink, face, behindFace) }
        return bitmap
    }

    /** `fade` is the wave's layers at even steps along it, or empty. */
    private fun drawPlot(
        c: Canvas,
        plot: RectF,
        s: Snapshot,
        text: Paint,
        alpha: (Float) -> Int,
        quiet: (Float) -> Int,
        shadow: (Paint) -> Unit,
        shaded: Boolean,
        dotted: Boolean,
        fade: List<List<Int>>,
        density: Float,
        theme: ThemeColors?,
        face: Drawable?,
        behindFace: Int?,
    ) {
        fun dp(v: Float) = v * density
        val width = plot.width()
        val height = plot.height()
        // A face is bigger than a dot, though less so on a short card.
        val faceR = if (face == null) 0f else (height * 0.15f).coerceIn(dp(8f), dp(12f))
        val pad = max(dp(6f), faceR)
        // The stripes hang below the wave, so it is fitted above them.
        val stripes = theme?.stripes.orEmpty()
        // Many of them are thinner, to leave the wave its shape.
        val most = min(height * 0.24f, width * 0.055f) / max(1, stripes.size)
        val stripe = min((height * 0.035f).coerceIn(dp(2f), dp(5f)), max(dp(1.6f), most))
        val band = stripe * stripes.size
        val lineH = text.descent() - text.ascent()
        // Labels beyond the wave need room there; a short card has none.
        val outside = s.outside && height > 4.5f * lineH
        val place = if (s.outside) placeWave(s.heights, height - band, if (outside) lineH + dp(8f) else pad, 0f, s.least)
            // Room for two lines of labels, which can stack.
            else placeWave(s.heights, height - band, pad, 2 * lineH + dp(4f))
        val mid = place.horizon
        c.save()
        c.translate(plot.left, plot.top)

        val n = s.heights.size - 1
        fun xAt(f: Double) = (f * width).toFloat()
        fun yAt(h: Double) = (mid - h * place.scale).toFloat()
        val xs = (0..n).map { xAt(it.toDouble() / n) }
        val ys = s.heights.map { yAt(it) }

        // Day (above) and night (below) filled to the horizon.
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        for (above in if (shaded) listOf(true, false) else emptyList()) {
            val path = Path()
            var drawing = false
            for (i in 0..n) {
                val inside = if (above) s.heights[i] >= 0 else s.heights[i] <= 0
                if (inside) {
                    if (!drawing) { path.moveTo(xs[i], mid); drawing = true }
                    path.lineTo(xs[i], ys[i])
                } else if (drawing) {
                    path.lineTo(xs[i], mid); drawing = false
                }
            }
            if (drawing) path.lineTo(xs[n], mid)
            fill.color = theme?.fill ?: alpha(if (above) 0.16f else 0.10f)
            c.drawPath(path, fill)
        }

        // The dotted horizon.
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, dp(1f))
            color = alpha(0.45f)
            pathEffect = DashPathEffect(floatArrayOf(dp(1.5f), dp(4f)), 0f)
        }
        c.drawLine(0f, mid, width, mid, line)

        // The wave.
        val wave = Path().apply {
            moveTo(xs[0], ys[0])
            for (i in 1..n) lineTo(xs[i], ys[i])
        }
        line.pathEffect = null
        // A theme whose wave matches its text keeps them matching.
        val layers = stripes.ifEmpty { listOf(theme?.line?.takeIf { it != theme.ink } ?: alpha(0.9f)) }
        fun colour(p: Paint, layer: Int) {
            p.color = layers[layer]
            p.shader = if (fade.size < 2) null
                else LinearGradient(0f, 0f, width, 0f, IntArray(fade.size) { fade[it][layer] }, null, Shader.TileMode.CLAMP)
        }
        if (dotted) {
            if (stripes.isEmpty()) shadow(line)
            line.style = Paint.Style.FILL
            val size = if (stripes.isEmpty()) dp(2.8f) else stripe
            dots(xs, ys, layers.size, size).forEachIndexed { layer, row ->
                colour(line, layer)
                for ((x, y) in row) c.drawCircle(x, y, size * 0.42f, line)
            }
        } else if (stripes.isNotEmpty()) drawStripes(c, xs, ys, height, stripes.size, ::colour, stripe, dp(1.5f))
        else {
            shadow(line)
            line.strokeWidth = dp(2f)
            line.strokeCap = Paint.Cap.ROUND
            line.strokeJoin = Paint.Join.ROUND
            colour(line, 0)
            c.drawPath(wave, line)
        }

        // Where now is. A face stays on the card at either end.
        val now = s.nowFraction?.let { f ->
            val i = (f * n).coerceIn(0.0, n.toDouble())
            val lo = i.toInt().coerceAtMost(n - 1)
            val t = i - lo
            val x = xAt(f)
            (if (face == null) x else x.coerceIn(faceR - dp(4f), width - faceR + dp(4f))) to yAt(s.heights[lo] * (1 - t) + s.heights[lo + 1] * t)
        }

        // Labels, placed as the Omarchy chart places them.
        text.color = alpha(1f)
        fun laid(s: Snapshot) = layout(s, width, mid, text, density, ys, band)
        var labels = if (s.outside && !outside) emptyList() else laid(s)
        // A small card may not have room for every time.
        if (labels.isNotEmpty() && labels.all { it.marker != null }) {
            val coming = s.markers.filter { it.fraction >= (s.nowFraction ?: 0.0) }.minByOrNull { it.fraction }
            val keep = roomy(labels.map { Tag(Box(it.x, it.y, it.w, it.h), it.marker?.role == "context", it.marker === coming) }, xs, ys, max(band, dp(2f)), -dp(6f))
            if (false in keep) labels = laid(s.copy(markers = labels.filterIndexed { i, _ -> keep[i] }.mapNotNull { it.marker }))
        }
        if (face != null && now != null) {
            val r = faceR + dp(2f)
            val taken = Box(now.first - r, now.second - r, 2 * r, 2 * r)
            for (l in labels) {
                val others = labels.filter { it !== l }.map { Box(it.x, it.y, it.w, it.h) }
                val clear = Box(l.x, l.y, l.w, l.h).clearOf(taken, others, width, height)
                l.x = clear.x
                l.y = clear.y
            }
        }
        val measure = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, dp(1f))
            color = alpha(0.55f)
        }
        for (l in labels) {
            text.color = if (l.dim) quiet(0.62f) else alpha(1f)
            c.drawText(l.text, l.x, l.y - text.ascent(), text)
            val m = l.measure ?: continue
            // Measuring lines: from the start to the text, the text to the end.
            val ly = round(l.y + l.h / 2)
            val tick = dp(3f)
            val gap = dp(4f)
            c.drawLine(m.first, ly, max(m.first, l.x - gap), ly, measure)
            c.drawLine(min(m.second, l.x + l.w + gap), ly, m.second, ly, measure)
            c.drawLine(m.first, ly - tick, m.first, ly + tick, measure)
            c.drawLine(m.second, ly - tick, m.second, ly + tick, measure)
        }

        // Now.
        now?.let { (x, y) ->
            if (face != null) {
                drawFace(c, face, x, y, faceR, behindFace)
                return@let
            }
            if (theme != null) {
                fill.color = theme.paper
                c.drawCircle(x, y, dp(6f), fill)
            }
            fill.color = theme?.dot ?: alpha(1f)
            c.drawCircle(x, y, dp(4f), fill)
        }
        c.restore()
    }

    /** The sun from the icon, as the dot. */
    private fun drawFace(c: Canvas, face: Drawable, x: Float, y: Float, r: Float, behind: Int?) {
        if (behind != null) c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = behind })
        face.setBounds((x - r).roundToInt(), (y - r).roundToInt(), (x + r).roundToInt(), (y + r).roundToInt())
        face.draw(c)
    }

    /** Bands of colour following the wave's lower side. Each is a stroke
     *  centred on the wave, widest first, with the upper half cut away: that
     *  keeps them even around tight bends. */
    private fun drawStripes(c: Canvas, xs: List<Float>, ys: List<Float>, height: Float, count: Int, colour: (Paint, Int) -> Unit, stripe: Float, edge: Float) {
        val n = xs.size - 1
        val reach = stripe * count * 2
        fun beyond(end: Int, next: Int): Pair<Float, Float> {
            val dx = xs[end] - xs[next]
            val out = if (end == 0) -reach else reach
            return xs[end] + out to ys[end] + (if (dx == 0f) 0f else (ys[end] - ys[next]) / dx * out)
        }
        val from = beyond(0, 1)
        val to = beyond(n, n - 1)
        // Run past both ends, so the bands are cut off straight.
        val path = Path().apply {
            moveTo(from.first, from.second)
            for (i in 0..n) lineTo(xs[i], ys[i])
            lineTo(to.first, to.second)
        }
        val below = Path(path).apply {
            lineTo(to.first, height + reach)
            lineTo(from.first, height + reach)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        // Every band stops at the same upright line, on a whole pixel.
        c.save()
        c.clipRect(ceil(xs[0]), -reach, floor(xs[n]), height + reach)
        c.save()
        c.clipPath(below)
        for (i in count - 1 downTo 0) {
            colour(paint, i)
            paint.strokeWidth = 2 * stripe * (i + 1)
            c.drawPath(path, paint)
        }
        c.restore()
        // Smooths the top, which the cutting away leaves jagged.
        colour(paint, 0)
        paint.strokeWidth = edge
        c.drawPath(path, paint)
        c.restore()
    }

    private class Label(
        val text: String, val dim: Boolean, val above: Boolean,
        val w: Float, val h: Float, var x: Float, var y: Float,
        val measure: Pair<Float, Float>? = null,
        /** The rising or setting it's for. */
        val marker: Marker? = null,
    )

    /** HorizonChart.qml's `labels`: rise times left of a rise and set times
     *  right of a set, above the horizon, dropping below when they'd run off
     *  the card; lengths centred between measuring lines; the lunar cycle's
     *  dates under a peak or over a trough, clear of the wave; the year's
     *  longest and shortest days beyond them. Overlaps stack away from the
     *  horizon. */
    private fun layout(s: Snapshot, width: Float, mid: Float, text: Paint, density: Float, ys: List<Float>, band: Float): List<Label> {
        val gapX = 5 * density
        val gapY = 3 * density
        val h = text.descent() - text.ascent()
        fun clampX(x: Float, w: Float) = max(0f, min(x, width - w))
        val out = mutableListOf<Label>()

        if (s.labelMode == LabelMode.SECTIONS) {
            for (sec in s.sections) {
                val w = text.measureText(sec.text)
                val cx = ((sec.a + sec.b) / 2 * width).toFloat()
                out += Label(
                    sec.text, false, !sec.day, w, h,
                    clampX(cx - w / 2, w),
                    if (sec.day) mid + gapY else mid - gapY - h,
                    (sec.a * width).toFloat() to (sec.b * width).toFloat(),
                )
            }
            return out
        }

        for (m in s.markers) {
            val x = (m.fraction * width).toFloat()
            val own = m.text
            if (own != null) {
                val w = text.measureText(own)
                val peak = m.place == "peak"
                val left = clampX(x - w / 2, w)
                // The wave over the label's width: go past its nearest point,
                // with room for the now dot, but not across the horizon.
                val clear = 6 * density
                val n = ys.size - 1
                val from = ((left - clear) / width * n).toInt().coerceIn(0, n)
                val to = ceil((left + w + clear) / width * n).toInt().coerceIn(from, n)
                val span = ys.subList(from, to + 1)
                val y = if (s.outside) (if (peak) span.min() - clear - h else span.max() + band + clear)
                    else if (peak) min(span.max() + band + clear, mid - gapY - h)
                    else max(span.min() - clear - h, mid + gapY)
                out += Label(own, m.role == "context", peak, w, h, left, y)
                continue
            }
            val rise = m.kind.contains("rise")
            val label = if (s.labelMode == LabelMode.WHEN) m.whenText else m.clock
            val w = text.measureText(label)
            val aboveX = if (rise) x - gapX - w else x + gapX
            val fitsAbove = aboveX >= 0 && aboveX + w <= width
            // Below the horizon the stripes are on the label's side: go past
            // them, which takes further the flatter the wave is there.
            val i = (m.fraction * (ys.size - 1)).toInt().coerceIn(0, ys.size - 2)
            val run = width / (ys.size - 1)
            val drop = abs(ys[i + 1] - ys[i])
            val past = if (band == 0f) 0f else min(3 * band, band * hypot(run, drop) / max(drop, 0.01f))
            val belowX = if (rise) x + gapX + past else x - gapX - past - w
            out += Label(label, m.role == "context", fitsAbove, w, h,
                clampX(if (fitsAbove) aboveX else belowX, w),
                if (fitsAbove) mid - gapY - h else mid + gapY, marker = m)
        }

        out.sortBy { it.x }
        for (j in out.indices) {
            for (k in 0 until j) {
                val a = out[k]
                val b = out[j]
                if (a.above != b.above) continue
                val overlapX = b.x < a.x + a.w + gapX && a.x < b.x + b.w + gapX
                val overlapY = b.y < a.y + a.h && a.y < b.y + b.h
                if (overlapX && overlapY) b.y = if (b.above) a.y - b.h - 1 else a.y + a.h + 1
            }
        }
        return out
    }

    private fun drawSun(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, stroke: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        c.drawCircle(cx, cy, r * 0.62f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 8) {
            val a = i * PI / 4
            c.drawLine(
                cx + (r * 0.95f * cos(a)).toFloat(), cy + (r * 0.95f * sin(a)).toFloat(),
                cx + (r * 1.45f * cos(a)).toFloat(), cy + (r * 1.45f * sin(a)).toFloat(), p,
            )
        }
    }

    private fun drawMoon(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        // A cut-out rather than a paper-coloured disc: there may be no paper.
        val disc = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        val bite = Path().apply { addCircle(cx + r * 0.45f, cy - r * 0.3f, r * 0.85f, Path.Direction.CW) }
        disc.op(bite, Path.Op.DIFFERENCE)
        c.drawPath(disc, p)
    }

    /** A circle with a quarter filled in: one season of the four. */
    private fun drawSeasons(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, stroke: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        // One path, so the overlap isn't darker where the colour is faint.
        val ring = Path().apply {
            addCircle(cx, cy, r + stroke / 2, Path.Direction.CW)
            op(Path().apply { addCircle(cx, cy, r - stroke / 2, Path.Direction.CW) }, Path.Op.DIFFERENCE)
        }
        val quarter = Path().apply {
            moveTo(cx, cy)
            arcTo(RectF(cx - r, cy - r, cx + r, cy + r), -90f, 90f)
            close()
        }
        ring.op(quarter, Path.Op.UNION)
        c.drawPath(ring, p)
    }

    /** How far a year has got, under a few words. In steps it's filled so far;
     *  without, there's a mark on it. Solid, it's a bar in the year's colours;
     *  dotted, one piece for each month. */
    private fun drawSteps(
        c: Canvas,
        plot: RectF,
        steps: Steps,
        bar: Bar?,
        dotted: Boolean,
        text: Paint,
        alpha: (Float) -> Int,
        quiet: (Float) -> Int,
        shadow: (Paint) -> Unit,
        density: Float,
        ink: Ink,
        face: Drawable?,
        behindFace: Int?,
    ) {
        fun dp(v: Float) = v * density
        val left = plot.left + dp(8f)
        val room = plot.width() - dp(16f)
        val full = text.textSize
        val lineH = text.descent() - text.ascent()

        // The words, centred above the row, as many as there's height for.
        val high = plot.height() - if (bar != null && !(dotted && steps.count > 0)) dp(26f) else if (steps.count > 0) dp(18f) else 0f
        if (high >= lineH) {
            text.textSize = (full * 2.3f).coerceAtMost(max(full, high * 0.5f))
            while (text.measureText(steps.big) > room && text.textSize > full) text.textSize -= full * 0.05f
            val bigH = text.descent() - text.ascent()
            val both = bigH + lineH <= high
            val top = plot.top + (high - bigH - (if (both) lineH else 0f)) / 2
            text.color = alpha(1f)
            c.drawText(ellipsize(steps.big, text, room), left, top - text.ascent(), text)
            text.textSize = full
            if (both) {
                text.color = quiet(0.72f)
                c.drawText(ellipsize(steps.small, text, room), left, top + bigH - text.ascent(), text)
            }
        }

        if (bar != null && !(dotted && steps.count > 0) && plot.height() >= dp(18f)) {
            val y = plot.bottom - dp(10f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            shadow(p)
            p.shader = LinearGradient(left, 0f, left + room, 0f, IntArray(bar.tones.size) { bar.tones[it].season() }, null, Shader.TileMode.CLAMP)
            fun piece(from: Float, to: Float) = c.drawRoundRect(RectF(from, y - dp(6f), to, y + dp(6f)), dp(6f), dp(6f), p)
            if (steps.count > 0) {
                val rest = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(0.22f) }
                c.drawRoundRect(RectF(left, y - dp(6f), left + room, y + dp(6f)), dp(6f), dp(6f), rest)
                piece(left, left + max(dp(12f), room * bar.fraction.toFloat()))
                return
            }
            val pieces = if (dotted) 12 else 1
            for (i in 0 until pieces) piece(left + room * i / pieces + (if (i > 0) dp(2f) else 0f), left + room * (i + 1) / pieces - (if (i < pieces - 1) dp(2f) else 0f))
            p.shader = null
            p.clearShadowLayer()
            // Kept on the bar's straight part, as a slider's is.
            val x = left + dp(6f) + (room - dp(12f)) * bar.fraction.toFloat()
            if (face != null) {
                drawFace(c, face, x, y, min(dp(12f), plot.height() - dp(10f)), behindFace)
                return
            }
            p.color = ink.halo
            c.drawCircle(x, y, dp(9f), p)
            p.color = ink.theme?.dot?.takeIf { it != ink.theme.ink } ?: alpha(1f)
            c.drawCircle(x, y, dp(6.5f), p)
        }
        if (steps.count == 0 || (bar != null && !dotted)) return
        val y = plot.bottom - dp(8f)
        val each = room / steps.count
        val row = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(5f)
            strokeCap = Paint.Cap.ROUND
        }
        val now = (steps.fraction * steps.count).toInt()
        for (i in 0 until steps.count) {
            val from = left + i * each + dp(4f)
            val to = left + (i + 1) * each - dp(4f)
            row.clearShadowLayer()
            row.color = alpha(0.22f)
            c.drawLine(from, y, to, y, row)
            if (i > now) continue
            shadow(row)
            row.color = if (i == now) ink.theme?.accent ?: alpha(1f) else alpha(1f)
            val part = if (i == now) (steps.fraction * steps.count - now).toFloat() else 1f
            c.drawLine(from, y, from + (to - from) * part, y, row)
        }
    }

    private fun ellipsize(s: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(s) <= maxWidth) return s
        var t = s
        while (t.isNotEmpty() && paint.measureText("$t…") > maxWidth) t = t.dropLast(1)
        return "$t…"
    }

}
