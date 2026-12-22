package io.github.oxdegendeveloper.solarclock

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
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
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.oxdegendeveloper.solarclock.core.Background
import io.github.oxdegendeveloper.solarclock.core.BottomLine
import io.github.oxdegendeveloper.solarclock.core.Choice
import io.github.oxdegendeveloper.solarclock.core.InkColor
import io.github.oxdegendeveloper.solarclock.core.Look
import io.github.oxdegendeveloper.solarclock.core.LookBook
import io.github.oxdegendeveloper.solarclock.core.Place
import io.github.oxdegendeveloper.solarclock.core.Shading
import io.github.oxdegendeveloper.solarclock.core.Showing
import io.github.oxdegendeveloper.solarclock.core.Style
import io.github.oxdegendeveloper.solarclock.core.TextFont
import io.github.oxdegendeveloper.solarclock.core.TextScale
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * The app's main screen: the saved looks, and the one being edited, shown full
 * width and working like the widget (tap the wave for the next view, ☀ ☾ to
 * switch body). Edits are kept as they are made, and reach its widgets. If a launcher can't hold widgets, this is the clock.
 */
class MainActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var book: LookBook

    /** The look shown and edited. */
    private val look: Look get() = book.look(book.editing)
    private lateinit var lookRow: LinearLayout
    private lateinit var deleteButton: Button
    private lateinit var changeButton: Button
    private lateinit var preview: ImageView
    private lateinit var placeText: TextView
    private lateinit var search: EditText
    private lateinit var results: LinearLayout
    private var searchSeq = 0
    private var drawSeq = 0

    /** The look the page was last filled in for. */
    private var shown = 0

    /** Re-marks each setting's choices, when another look is opened. */
    private val marks = mutableListOf<() -> Unit>()

    /** The widget whose place was tapped to get here, if that's how. */
    private var fromWidget = AppWidgetManager.INVALID_APPWIDGET_ID

    /** The look waiting for the location permission. */
    private var locating = 0
    private val tick = object : Runnable {
        override fun run() {
            redraw()
            main.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        book = lookBook(this)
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
        lookRow = LinearLayout(this)
        column.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(lookRow)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        preview = ImageView(this).apply {
            adjustViewBounds = true
            setOnTouchListener { v, e -> onPreviewTouch(v, e) }
        }
        column.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(260)).apply {
            topMargin = dp(16)
        })
        column.addView(TextView(this).apply {
            text = "This is what a widget with this look opens on. Tap the wave for the next view; " +
                "tap ☀ or ☾ to switch between the sun and the moon."
            alpha = 0.7f
        })
        deleteButton = Button(this).apply {
            text = "Delete"
            setOnClickListener { askDelete() }
        }
        column.addView(LinearLayout(this).apply {
            addView(Button(context).apply {
                text = "Rename"
                setOnClickListener { askName() }
            })
            addView(deleteButton)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        changeButton = Button(this).apply {
            text = "Use a different look for this widget"
            setOnClickListener { changeWidget() }
        }
        column.addView(changeButton, LinearLayout.LayoutParams(-2, -2))

        column.addView(TextView(this).apply {
            text = "Style"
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
            setOnClickListener { useDeviceLocation(look.id) }
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
        column.addView(TextView(this).apply {
            text = "To add the widget, long-press your home screen and choose Widgets, then Solar Clock, then a look. " +
                "The sky is computed on this device; searching beyond the built-in cities uses Open-Meteo."
            alpha = 0.6f
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })

        val page = ScrollView(this).apply { addView(column) }
        setContentView(page)
        keepClearOfBars(page)
        // After a rotation, stay on the look that was open.
        openedFrom(intent, choose = savedInstanceState == null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openedFrom(intent, choose = true)
    }

    /** Opened from a widget: show that widget's look. */
    private fun openedFrom(intent: Intent, choose: Boolean) {
        fromWidget = intent.getIntExtra(SolarWidget.EXTRA_WIDGET, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (choose && fromWidget in SolarWidget.allIds(this)) book.editing = book.showing(fromWidget).look.id
        showLook()
    }

    override fun onResume() {
        super.onResume()
        // The page must name the look that edits go to.
        if (shown != look.id) showLook()
        main.post(tick)
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(tick)
    }

    /** Fills the page in for the look being edited. */
    private fun showLook() {
        shown = look.id
        showLookRow()
        marks.forEach { it() }
        deleteButton.isEnabled = book.looks().size > 1
        changeButton.visibility = if (fromWidget in SolarWidget.allIds(this)) View.VISIBLE else View.GONE
        // Also drops any search still running, which was for another look.
        search.setText("")
        showPlace()
        redraw()
    }

    private fun showLookRow() {
        val open = look.id
        lookRow.removeAllViews()
        fun add(label: String, on: Boolean, tapped: () -> Unit) {
            val chip = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                minHeight = dp(44)
                setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener { tapped() }
            }
            mark(chip, on)
            lookRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
            // Once it's laid out, bring the open look into view.
            if (on) chip.post { (lookRow.parent as HorizontalScrollView).scrollTo(chip.left - dp(24), 0) }
        }
        for (l in book.looks()) add(l.name, l.id == open) { edit(l.id) }
        add("+ New", false) {
            edit(book.copy(look.id).id)
            askName()
        }
    }

    private fun edit(id: Int) {
        book.editing = id
        showLook()
    }

    private fun askName() {
        val named = look
        val field = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(LookBook.MAX_NAME))
            setText(named.name)
            selectAll()
        }
        val box = LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(field, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("Name this look")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                book.save(book.look(named.id).copy(name = field.text.toString()))
                showLookRow()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askDelete() {
        val doomed = look
        val next = book.looks().firstOrNull { it.id != doomed.id } ?: return
        AlertDialog.Builder(this)
            .setMessage("Delete \"${doomed.name}\"? Widgets using it will switch to \"${next.name}\".")
            .setPositiveButton("Delete") { _, _ ->
                book.delete(doomed.id)
                edit(next.id)
                SolarWidget.refreshAll(this)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun changeWidget() {
        val pick = Intent(this, PickLookActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, fromWidget)
        @Suppress("DEPRECATION") // Its replacement needs a library.
        startActivityForResult(pick, PICK_LOOK)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == PICK_LOOK && resultCode == RESULT_OK) edit(book.showing(fromWidget).look.id)
    }

    private fun showPlace() {
        val place = look.place
        placeText.text = if (place == null) "No place for this look yet" else "Place for this look: ${place.name}" +
            (if (place.detail.isNotBlank()) ", ${place.detail}" else "")
    }

    private fun mark(chip: TextView, on: Boolean) {
        chip.isSelected = on
        chip.setTextColor(if (on) Color.WHITE else Color.BLACK)
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(if (on) Color.BLACK else Color.TRANSPARENT)
            setStroke(dp(1), Color.BLACK)
        }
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
        fun markAll() = chips.forEachIndexed { i, chip -> mark(chip, options[i] == current(look.style)) }
        marks += ::markAll
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener {
                keep(look.copy(style = with(look.style, options[i])))
                markAll()
            }
            row.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(6) })
        }
        column.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    private fun redraw() {
        val width = preview.width.takeIf { it > 0 } ?: (resources.displayMetrics.widthPixels - dp(48))
        val showing = look.opening()
        // A slow drawing of an earlier look mustn't land on top of this one.
        val seq = ++drawSeq
        thread(name = "solar-clock-preview") {
            val bitmap = drawShowing(this, showing, width, dp(260), noPlace = "Choose a place below")
            val backdrop = backdrop(showing.look)
            main.post {
                if (seq != drawSeq) return@post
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
            e.y < header && e.x in (right - 2 * toggle)..(right - toggle) -> open(look.opening().viewTapped("sun"))
            e.y < header && e.x in (right - toggle)..right -> open(look.opening().viewTapped("moon"))
            e.y >= header -> open(look.opening().waveTapped())
            else -> search.requestFocus()
        }
        return true
    }

    /** What the preview shows is what the look opens on. */
    private fun open(showing: Showing) = keep(showing.look.copy(view = showing.view, state = showing.state))

    /** Saves an edited look, and redraws the preview and the widgets. */
    private fun keep(edited: Look) {
        book.save(edited)
        redraw()
        SolarWidget.refreshAll(this)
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
                setOnClickListener { pick(p, look.id) }
            })
        }
    }

    /** Gives a look its place. A location can take a while to arrive, so the
     *  look is the one it was asked for, which may not be the one open now. */
    private fun pick(place: Place, id: Int) {
        val target = book.looks().firstOrNull { it.id == id } ?: return
        keep(target.copy(place = place))
        if (id != look.id) return
        search.setText("")
        showPlace()
    }

    private fun useDeviceLocation(id: Int) {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            locating = id
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            return
        }
        val lm = getSystemService(LocationManager::class.java)
        val last = lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null) { pickLocation(last, id); return }
        val provider = lm.getProviders(true).firstOrNull { it != LocationManager.PASSIVE_PROVIDER }
        if (provider == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            say(id, "This device has no location to offer. Search for a city instead.")
            return
        }
        say(id, "Finding this device…")
        // Some devices (a Wi-Fi tablet without a network location service)
        // never answer, so give up after a while.
        val cancel = android.os.CancellationSignal()
        var answered = false
        main.postDelayed({
            if (!answered) {
                cancel.cancel()
                say(id, "This device didn't share a location. Search for a city instead.")
            }
        }, 15_000)
        lm.getCurrentLocation(provider, cancel, mainExecutor) { loc ->
            answered = true
            if (loc != null) pickLocation(loc, id) else say(id, "No location found. Search for a city instead.")
        }
    }

    /** How finding the location is going, while its look is still open. */
    private fun say(id: Int, text: String) {
        if (id == look.id) placeText.text = text
    }

    private fun pickLocation(loc: Location, id: Int) {
        // The device's own zone: "" means whatever the device is set to.
        pick(Place("Here", "%.2f, %.2f".format(loc.latitude, loc.longitude), loc.latitude, loc.longitude, ""), id)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) useDeviceLocation(if (locating != 0) locating else look.id)
    }

    private companion object {
        const val PICK_LOOK = 2
    }
}
