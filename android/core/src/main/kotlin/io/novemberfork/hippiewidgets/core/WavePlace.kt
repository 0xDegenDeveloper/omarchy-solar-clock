package io.novemberfork.hippiewidgets.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.max
import kotlin.math.min

/** Where the horizon goes, down from the top, and how far a height of 1 is
 *  from it. */
data class WavePlace(val horizon: Float, val scale: Float)

/**
 * Fits a wave to the chart's height by moving the horizon, keeping its shape:
 * the moon can climb three times as far above the horizon as it dips below,
 * or the reverse two weeks later. `pad` is kept clear at the top and bottom,
 * and `room` either side of the horizon, for the labels. A wave that doesn't
 * reach `least` from the horizon is drawn as small as it is.
 */
fun placeWave(heights: List<Double>, height: Float, pad: Float, room: Float, least: Double = 0.0): WavePlace {
    val up = max(least, heights.maxOrNull() ?: 0.0).toFloat()
    val down = max(least, -(heights.minOrNull() ?: 0.0)).toFloat()
    val mid = height / 2
    if (up + down <= 0f) return WavePlace(mid, max(1f, mid - pad))
    val wanted = pad + up * (height - 2 * pad) / (up + down)
    val horizon = if (room >= mid) mid else wanted.coerceIn(room, height - room)
    val scale = min(
        if (up > 0f) (horizon - pad) / up else Float.MAX_VALUE,
        if (down > 0f) (height - pad - horizon) / down else Float.MAX_VALUE,
    )
    return WavePlace(horizon, max(1f, scale))
}

/** Rows of dots along a wave, the first on it and each a step further below:
 *  as many in every row, one under another, with a whole column at each end.
 *  The rows are `size` apart square to the wave, as solid bands would be. */
fun dots(xs: List<Float>, ys: List<Float>, rows: Int, size: Float): List<List<Pair<Float, Float>>> {
    val n = xs.size - 1
    // How far along the wave each point is.
    val along = FloatArray(n + 1)
    for (i in 1..n) along[i] = along[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
    val inset = size / 2
    val room = along[n] - 2 * inset
    val count = maxOf(1, (room / (size * 1.3f)).roundToInt())
    var at = 0
    val columns = (0..count).map { k ->
        val far = inset + room * k / count
        while (at < n - 1 && along[at + 1] < far) at++
        val t = (far - along[at]) / maxOf(0.001f, along[at + 1] - along[at])
        // The slope over a few points, so that rows bend smoothly.
        val from = maxOf(0, at - 2)
        val to = minOf(n, at + 3)
        val slope = (ys[to] - ys[from]) / maxOf(0.001f, xs[to] - xs[from])
        Triple(xs[at] + (xs[at + 1] - xs[at]) * t, ys[at] + (ys[at + 1] - ys[at]) * t, size * minOf(2.5f, hypot(1f, slope)))
    }
    return List(rows) { row -> columns.map { (x, y, down) -> x to y + down * row } }
}

/** Something's place on the card. */
data class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
    fun hits(o: Box) = x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h

    /** Moved off `face`, the shortest way that stays on the card and off the
     *  others. Where it was, if it isn't in the way or there's no such way. */
    fun clearOf(face: Box, others: List<Box>, width: Float, height: Float): Box {
        if (!hits(face)) return this
        return listOf(copy(x = face.x - w), copy(x = face.x + face.w), copy(y = face.y - h), copy(y = face.y + face.h))
            .filter { b -> b.x >= 0f && b.x + b.w <= width && b.y >= 0f && b.y + b.h <= height && others.none { b.hits(it) } }
            .minByOrNull { abs(it.x - x) + abs(it.y - y) } ?: this
    }
}

/** A time's label: `extra` for one that's only there for context, `next` for
 *  the one coming up. */
data class Tag(val box: Box, val extra: Boolean, val next: Boolean)

/** Which labels to keep. All of them, unless they've been stacked above
 *  `top`: then not the extras, nor any on the wave, but always what's next.
 *  The wave is `band` thick, downwards. */
fun roomy(tags: List<Tag>, xs: List<Float>, ys: List<Float>, band: Float, top: Float): List<Boolean> {
    if (tags.none { it.box.y < top }) return tags.map { true }
    fun onWave(b: Box) = xs.indices.any { xs[it] in b.x..(b.x + b.w) && ys[it] < b.y + b.h && ys[it] + band > b.y }
    return tags.map { it.next || !(it.extra || onWave(it.box)) }
}
