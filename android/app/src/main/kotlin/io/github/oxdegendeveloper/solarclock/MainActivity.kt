package io.github.oxdegendeveloper.solarclock

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.oxdegendeveloper.solarclock.core.Place
import io.github.oxdegendeveloper.solarclock.core.Snapshot
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * The app's one screen: the clock, full width, working like the widget (tap
 * the wave for the next view, ☀ ☾ to switch body), and where the place is
 * chosen. If a launcher can't hold widgets, this is the clock.
 */
class MainActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var preview: ImageView
    private lateinit var placeText: TextView
    private lateinit var search: EditText
    private lateinit var results: LinearLayout
    private var searchSeq = 0
    private val tick = object : Runnable {
        override fun run() {
            redraw()
            main.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        val pad = dp(24)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            // Take focus first, so the search box (and the keyboard) wait
            // until it's tapped.
            isFocusableInTouchMode = true
            descendantFocusability = LinearLayout.FOCUS_BEFORE_DESCENDANTS
        }
        column.addView(TextView(this).apply {
            text = "Solar Clock"
            textSize = 22f
            typeface = Typeface.MONOSPACE
        })
        preview = ImageView(this).apply {
            adjustViewBounds = true
            setOnTouchListener { v, e -> onPreviewTouch(v, e) }
        }
        column.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(260)).apply {
            topMargin = dp(16)
        })
        column.addView(TextView(this).apply {
            text = "Tap the wave for the next view; tap ☀ or ☾ to switch between the sun and the moon."
            alpha = 0.7f
        })

        column.addView(TextView(this).apply {
            text = "Look"
            textSize = 16f
            typeface = Typeface.MONOSPACE
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })
        addChoices(column, "Background", Background.entries, { it.background }) { s, v -> s.copy(background = v) }
        addChoices(column, "Font", TextFont.entries, { it.font }) { s, v -> s.copy(font = v) }
        addChoices(column, "Text size", TextScale.entries, { it.size }) { s, v -> s.copy(size = v) }
        addChoices(column, "Colour", InkColor.entries, { it.ink }) { s, v -> s.copy(ink = v) }
        addChoices(column, "Wave", Shading.entries, { it.shading }) { s, v -> s.copy(shading = v) }
        addChoices(column, "Bottom line", BottomLine.entries, { it.bottomLine }) { s, v -> s.copy(bottomLine = v) }

        placeText = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.MONOSPACE
        }
        column.addView(placeText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })
        search = EditText(this).apply {
            hint = "Search a city"
            setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = onQuery(s?.toString() ?: "")
            })
        }
        column.addView(search)
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(results)
        column.addView(Button(this).apply {
            text = "Use this device's location"
            setOnClickListener { useDeviceLocation() }
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
        column.addView(TextView(this).apply {
            text = "To add the widget, long-press your home screen and choose Widgets, then Solar Clock. " +
                "The sky is computed on this device; searching beyond the built-in cities uses Open-Meteo."
            alpha = 0.6f
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })

        val page = ScrollView(this).apply { addView(column) }
        setContentView(page)
        keepClearOfBars(page)
        showPlace()
    }

    override fun onResume() {
        super.onResume()
        main.post(tick)
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(tick)
    }

    /** Android 15 draws apps under the system bars, so the page is padded by
     *  them (and the keyboard), with dark icons to show on its light ground. */
    private fun keepClearOfBars(page: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        page.setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
            )
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsets.CONSUMED
        }
        val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(dark, dark)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun showPlace() {
        val place = store.place
        placeText.text = if (place == null) "No place yet" else "Place: ${place.name}" +
            (if (place.detail.isNotBlank()) ", ${place.detail}" else "")
    }

    /** One look setting: its name, and a row of choices with the current one
     *  filled in. Picking one redraws the preview and the widgets. */
    private fun <T : Choice> addChoices(
        column: LinearLayout, name: String, options: List<T>, current: (Style) -> T, with: (Style, T) -> Style,
    ) {
        column.addView(TextView(this).apply {
            text = name
            alpha = 0.7f
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        val row = LinearLayout(this)
        val chips = options.map { option ->
            TextView(this).apply {
                text = option.label
                gravity = Gravity.CENTER
                minHeight = dp(44)
                contentDescription = "$name: ${option.label}"
            }
        }
        fun mark() = chips.forEachIndexed { i, chip ->
            val on = options[i] == current(store.style)
            chip.isSelected = on
            chip.setTextColor(if (on) Color.WHITE else Color.BLACK)
            chip.background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(if (on) Color.BLACK else Color.TRANSPARENT)
                setStroke(dp(1), Color.BLACK)
            }
        }
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener {
                store.style = with(store.style, options[i])
                mark()
                redraw()
                SolarWidget.refreshAll(this)
            }
            row.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(6) })
        }
        mark()
        column.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    /** Stands in for the wallpaper behind a see-through preview: its main
     *  colours, or a mid grey when the system won't say. */
    private fun backdrop(): GradientDrawable {
        val colors = Style.wallpaperColors(this)
        val main = colors?.primaryColor?.toArgb() ?: Color.DKGRAY
        val second = colors?.secondaryColor?.toArgb() ?: main
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(main, second)).apply {
            cornerRadius = dp(16).toFloat()
        }
    }

    private fun redraw() {
        val width = preview.width.takeIf { it > 0 } ?: (resources.displayMetrics.widthPixels - dp(48))
        val height = dp(260)
        val place = store.place
        val view = store.view
        val mode = store.mode
        val alt = store.alt
        val style = store.style
        val density = resources.displayMetrics.density
        val fontScale = resources.configuration.fontScale
        thread(name = "solar-clock-preview") {
            val snapshot = runCatching {
                SolarApp.withClock(this) { it.snapshot(place, view, mode, alt, System.currentTimeMillis().toDouble()) }
            }.getOrNull()
            val bitmap = Renderer.draw(
                snapshot ?: Snapshot.EMPTY,
                (place?.name?.takeIf { it.isNotBlank() } ?: "Set location").uppercase(),
                view, width, height, density, density * fontScale,
                style.resolveInk(this), style,
                message = if (place == null) "Choose a place below" else if (snapshot == null) "Couldn't compute the sky" else null,
            )
            val backdrop = if (style.background == Background.SOLID) null else backdrop()
            main.post {
                preview.setImageBitmap(bitmap)
                preview.background = backdrop
            }
        }
    }

    /** The same tap areas as the widget: the switch in the header's right
     *  corner, the wave below it. */
    private fun onPreviewTouch(v: View, e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_UP) return true
        val density = resources.displayMetrics.density
        val header = Renderer.HEADER_DP * density
        val right = v.width - Renderer.RIGHT_DP * density
        val toggle = Renderer.TOGGLE_DP * density
        when {
            e.y < header && e.x in (right - 2 * toggle)..(right - toggle) -> store.pickView("sun")
            e.y < header && e.x in (right - toggle)..right -> store.pickView("moon")
            e.y >= header -> store.state = store.state + 1
            else -> search.requestFocus()
        }
        redraw()
        SolarWidget.refreshAll(this)
        return true
    }

    private fun onQuery(query: String) {
        val seq = ++searchSeq
        val q = query.trim()
        if (q.isEmpty()) { showResults(emptyList()); return }
        thread {
            val offline = runCatching { SolarApp.withClock(this, scrubbable = true) { it.searchCities(q) } }.getOrDefault(emptyList())
            main.post { if (seq == searchSeq) showResults(offline) }
            if (q.length < 2) return@thread
            Thread.sleep(350)
            if (seq != searchSeq) return@thread
            val url = SolarApp.withClock(this, scrubbable = true) { it.geocodeUrl(q) }
            val raw = runCatching { fetch(url) }.getOrNull() ?: return@thread
            val merged = runCatching { SolarApp.withClock(this, scrubbable = true) { it.merge(q, raw) } }.getOrNull() ?: return@thread
            main.post { if (seq == searchSeq) showResults(merged) }
        }
    }

    private fun fetch(url: String): String? {
        if (url.isBlank()) return null
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        return try {
            if (conn.responseCode != 200) null
            else conn.inputStream.use { input ->
                val bytes = input.readNBytesCompat(65536)
                String(bytes, Charsets.UTF_8)
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun showResults(places: List<Place>) {
        results.removeAllViews()
        for (p in places) {
            results.addView(TextView(this).apply {
                text = if (p.detail.isNotBlank()) "${p.name}  ·  ${p.detail}" else p.name
                textSize = 16f
                setPadding(0, dp(10), 0, dp(10))
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { pick(p) }
            })
        }
    }

    private fun pick(place: Place) {
        store.place = place
        store.state = 0
        searchSeq++
        search.setText("")
        showResults(emptyList())
        showPlace()
        redraw()
        SolarWidget.refreshAll(this)
    }

    private fun useDeviceLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            return
        }
        val lm = getSystemService(LocationManager::class.java)
        val last = lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null) { pickLocation(last); return }
        val provider = lm.getProviders(true).firstOrNull { it != LocationManager.PASSIVE_PROVIDER }
        if (provider == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            placeText.text = "This device has no location to offer. Search for a city instead."
            return
        }
        placeText.text = "Finding this device…"
        // Some devices (a Wi-Fi tablet without a network location service)
        // never answer, so give up after a while.
        val cancel = android.os.CancellationSignal()
        var answered = false
        main.postDelayed({
            if (!answered) {
                cancel.cancel()
                placeText.text = "This device didn't share a location. Search for a city instead."
            }
        }, 15_000)
        lm.getCurrentLocation(provider, cancel, mainExecutor) { loc ->
            answered = true
            if (loc != null) pickLocation(loc) else placeText.text = "No location found. Search for a city instead."
        }
    }

    private fun pickLocation(loc: Location) {
        // The device's own zone: "" means whatever the device is set to.
        pick(Place("Here", "%.2f, %.2f".format(loc.latitude, loc.longitude), loc.latitude, loc.longitude, ""))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) useDeviceLocation()
    }
}
