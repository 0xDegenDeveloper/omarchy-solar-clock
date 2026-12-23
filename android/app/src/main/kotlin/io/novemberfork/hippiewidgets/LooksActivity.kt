package io.novemberfork.hippiewidgets

import android.Manifest
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import io.novemberfork.hippiewidgets.core.Background
import io.novemberfork.hippiewidgets.core.Choice
import io.novemberfork.hippiewidgets.core.Custom
import io.novemberfork.hippiewidgets.core.DayNight
import io.novemberfork.hippiewidgets.core.Dot
import io.novemberfork.hippiewidgets.core.Face
import io.novemberfork.hippiewidgets.core.Fade
import io.novemberfork.hippiewidgets.core.InkColor
import io.novemberfork.hippiewidgets.core.LineKind
import io.novemberfork.hippiewidgets.core.Look
import io.novemberfork.hippiewidgets.core.LookBook
import io.novemberfork.hippiewidgets.core.Place
import io.novemberfork.hippiewidgets.core.Shading
import io.novemberfork.hippiewidgets.core.Showing
import io.novemberfork.hippiewidgets.core.Sky
import io.novemberfork.hippiewidgets.core.Snapshot
import io.novemberfork.hippiewidgets.core.Style
import io.novemberfork.hippiewidgets.core.TextFont
import io.novemberfork.hippiewidgets.core.TextScale
import io.novemberfork.hippiewidgets.core.Theme
import io.novemberfork.hippiewidgets.core.unwrapped
import java.util.TimeZone
import kotlin.concurrent.thread
import kotlin.math.floor

/**
 * The app: the saved looks, and the one being edited, shown at the top and
 * working like the widget. Its first screen has what most people want; a row
 * leads to each sky's own settings, the style and the place. Edits are kept
 * as they are made, and reach its widgets. If a launcher can't hold widgets,
 * this is the clock.
 */
class LooksActivity : Screen() {
    private enum class Shown { LOOK, SKY, STYLE, CUSTOM, PLACE, SEARCH, SETTINGS, CREDITS }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var book: LookBook

    /** The look shown and edited. */
    private val look: Look get() = book.look(book.editing)

    private var screen = Shown.LOOK

    /** The one whose settings are open, on the SKY screen. */
    private var sky = Sky.SUN

    /** How the examples on it are written. */
    private var hours24 = false

    /** Where taps on the preview have taken it. Null is where it opens. */
    private var tried: Showing? = null

    private lateinit var header: LinearLayout
    private lateinit var preview: ImageView
    private lateinit var page: ScrollView
    private lateinit var column: LinearLayout

    // On the SEARCH screen.
    private var searchNote: TextView? = null
    private var search: EditText? = null
    private var results: LinearLayout? = null
    private var searchSeq = 0
    private var drawSeq = 0

    /** When the preview was last asked for, and whether it has arrived. */
    private var drawnAt = 0L
    private var drawn = false

    /** The OnBackInvokedCallback, while there's a screen to go back to. */
    private var backTaken: Any? = null

    /** The look the page was last filled in for. */
    private var shown = 0

    /** Re-marks each setting's choices on the open screen. */
    private val marks = mutableListOf<() -> Unit>()

    /** The app icon picked, until it's put on. */
    private var icon: AppIcon? = null

    /** The colors there were when their page was opened. */
    private var opened: Custom? = null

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
        header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        preview = ImageView(this).apply {
            adjustViewBounds = true
            setOnTouchListener { v, e -> onPreviewTouch(v, e) }
            // From a keyboard or a screen reader; fingers go to the line above.
            setOnClickListener { tapWave(); redraw(aloud = true) }
            accessibilityDelegate = previewReader
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(32))
        }
        page = ScrollView(this).apply { addView(column) }
        val all = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Take focus first, so the search box (and the keyboard) wait
            // until it's tapped.
            isFocusableInTouchMode = true
            descendantFocusability = LinearLayout.FOCUS_BEFORE_DESCENDANTS
            addView(header, LinearLayout.LayoutParams(-1, dp(64)))
            addView(preview, LinearLayout.LayoutParams(-1, previewHeight()).apply { setMargins(dp(24), dp(4), dp(24), dp(8)) })
            addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(all)
        keepClearOfBars(all)
        // After a rotation, stay on the look and the screen that were open.
        if (savedInstanceState != null) {
            screen = Shown.entries.firstOrNull { it.name == savedInstanceState.getString("screen") } ?: Shown.LOOK
            sky = Sky.of(savedInstanceState.getString("sky")) ?: Sky.SUN
            icon = AppIcon.entries.firstOrNull { it.name == savedInstanceState.getString("icon") }
        }
        openedFrom(intent, choose = savedInstanceState == null)
        savedInstanceState?.getString("query")?.let { search?.setText(it) }
        if (savedInstanceState == null) waitForPreview(all)
        thread(name = "hippie-widgets-zones") { runCatching { SolarApp.fillZones(applicationContext) } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", screen.name)
        outState.putString("sky", sky.name)
        outState.putString("icon", icon?.name)
        outState.putString("query", search?.text?.toString())
    }

    /** Leaves the loading screen up until the preview is there to see, since
     *  the engine takes a moment to load. Not for long, though. */
    private fun waitForPreview(all: View) {
        val until = SystemClock.uptimeMillis() + 1500
        all.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!drawn && preview.visibility == View.VISIBLE && SystemClock.uptimeMillis() < until) return false
                all.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    /** It stays put while the settings scroll, so it can't take the page. */
    private fun previewHeight() = minOf(dp(210), resources.displayMetrics.heightPixels * 3 / 10)

    /** Android 13 and later want to know ahead whether Back stays in the app. */
    private fun takeBack(inside: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || inside == (backTaken != null)) return
        val taken = backTaken as OnBackInvokedCallback?
        if (taken != null) onBackInvokedDispatcher.unregisterOnBackInvokedCallback(taken)
        backTaken = if (!inside) null else OnBackInvokedCallback { back() }.also {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it)
        }
    }

    /** And the ones before it call this. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (screen == Shown.LOOK) super.onBackPressed() else back()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        screen = Shown.LOOK
        openedFrom(intent, choose = true)
    }

    /** Opened from a widget: show that widget's look. */
    private fun openedFrom(intent: Intent, choose: Boolean) {
        val widget = intent.getIntExtra(SolarWidget.EXTRA_WIDGET, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (choose && widget in SolarWidget.allIds(this)) book.editing = book.showing(widget).look.id
        go(screen)
    }

    override fun onResume() {
        super.onResume()
        // The page must name the look that edits go to.
        if (shown != look.id) go(Shown.LOOK)
        // Its examples are written in the phone's 12 or 24 hours.
        else if (screen == Shown.SKY && hours24 != DateFormat.is24HourFormat(this)) go(Shown.SKY)
        // Opening the app has just drawn it.
        main.postDelayed(tick, if (SystemClock.uptimeMillis() - drawnAt < 1000) 30_000 else 0)
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(tick)
    }

    override fun onStop() {
        super.onStop()
        // Not before: Android may close an app whose icon changes.
        if (!isChangingConfigurations) icon?.let { AppIcon.use(this, it); icon = null }
        leaveSearch()
        SolarWidget.updatePickerPreview(this)
    }

    /** Fills the page in for the look being edited. */
    private fun go(to: Shown, message: String = "") {
        screen = to
        shown = look.id
        takeBack(to != Shown.LOOK)
        tried = if (to == Shown.SKY && look.of(sky).on) look.open(sky) else null
        // Also drops any search still running.
        leaveSearch()
        searchSeq++
        searchNote = null
        search = null
        results = null
        marks.clear()
        header.removeAllViews()
        column.removeAllViews()
        // The keyboard needs the room, and the rest aren't about a look.
        preview.visibility = if (to in listOf(Shown.SEARCH, Shown.SETTINGS, Shown.CREDITS)) View.GONE else View.VISIBLE
        when (to) {
            Shown.LOOK -> { showTabs(); fillLook() }
            Shown.SKY -> { showBack(sky.label); fillSky() }
            Shown.STYLE -> { showBack("Style"); fillStyle() }
            Shown.CUSTOM -> { showBack("Custom colors"); fillCustom() }
            Shown.PLACE -> { showBack("Place"); fillPlace() }
            Shown.SEARCH -> { showBack(if (look.place == null) "Choose a place" else "Change place"); fillSearch() }
            Shown.SETTINGS -> { showBack("Settings"); fillSettings() }
            Shown.CREDITS -> { showBack("Credits"); fillCredits() }
        }
        marks.forEach { it() }
        page.scrollTo(0, 0)
        redraw()
        if (message.isNotEmpty()) say(message)
    }

    private fun say(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun back() {
        // There's no Save button, so it says that nothing was lost.
        val saved = screen == Shown.CUSTOM && look.style.custom != opened
        go(when {
            screen == Shown.SEARCH && look.place != null -> Shown.PLACE
            screen == Shown.CREDITS -> Shown.SETTINGS
            else -> Shown.LOOK
        }, if (saved) "Your colors are saved." else "")
    }

    /** Asks before a tap that takes something away, if it does. */
    private fun ask(loses: Boolean, message: String, yes: String, then: () -> Unit) {
        if (!loses) return then()
        AlertDialog.Builder(this).setMessage(message).setPositiveButton(yes) { _, _ -> then() }.setNegativeButton("Cancel", null).show()
    }

    /** The place that is set, or straight to the search if none is. */
    private fun openPlace() = if (look.place != null) go(Shown.PLACE) else openSearch()

    private fun openSearch() {
        go(Shown.SEARCH)
        val box = search ?: return
        box.requestFocus()
        box.post { getSystemService(InputMethodManager::class.java).showSoftInput(box, 0) }
    }

    private fun showBack(title: String) {
        header.addView(TextView(this).apply {
            text = "‹  $title"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), 0, dp(24), 0)
            contentDescription = "Back from $title"
            setOnClickListener { back() }
        }, LinearLayout.LayoutParams(-2, -1))
    }

    /** The looks, and a way to start another. */
    private fun showTabs() {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), 0, dp(24), 0)
        }
        val scroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row, LinearLayout.LayoutParams(-2, -1))
        }
        header.addView(scroller, LinearLayout.LayoutParams(-1, -1))
        fun chip(label: String, tapped: () -> Unit) = TextView(this).apply {
            text = label
            textSize = 16f
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { tapped() }
            row.addView(this, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
        for (l in book.looks()) {
            val chip = chip(l.name) { edit(l.id) }
            mark(chip, l.id == look.id)
            // Once it's laid out, bring the open look into view.
            if (l.id == look.id) chip.post { scroller.scrollTo(chip.left - dp(24), 0) }
        }
        chip("+ New") { edit(book.fresh(look.id).id, if (look.place == null) "A fresh look." else "A fresh look, with your place filled in.") }
    }

    private fun heading(name: String) = column.addView(TextView(this).apply {
        text = name
        textSize = 16f
        setTypeface(typeface, Typeface.BOLD)
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18); bottomMargin = dp(6) })

    private fun note(words: String) = column.addView(TextView(this).apply {
        text = words
        alpha = 0.85f
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })

    private fun button(name: String, tapped: () -> Unit) = Button(this).apply {
        text = name
        isAllCaps = false
        textSize = 16f
        setOnClickListener { tapped() }
    }

    private fun fillLook() {
        heading("Theme")
        addThemes(column)

        val own = Rows<Sky>(this)
        val colors = own.add("Custom colors", open = { go(Shown.CUSTOM) })
        column.addView(own, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        marks += {
            own.visibility = if (look.style.theme == Theme.CUSTOM) View.VISIBLE else View.GONE
            colors.detail = look.style.custom?.let { c -> if (c.layers.size == 1) "A line, a card, and the rest" else "${c.layers.size} layers, a card, and the rest" }.orEmpty()
        }

        heading("Shows")
        val skies = Rows<Sky>(this) { order ->
            keep(look.reordered(order))
            marks.forEach { it() }
        }
        for (s in look.skies.map { it.sky }) {
            val row = skies.add(
                s.label, item = s, on = look.of(s).on,
                open = { sky = s; go(Shown.SKY) },
                flip = { on -> look.of(s).on == on || accept(look.toggled(s)) },
            )
            marks += {
                val views = look.of(s).showing.size
                row.detail = when {
                    !look.of(s).on -> "Off"
                    look.opening().sky == s -> "Opens on this"
                    else -> if (views == 1) "1 view" else "$views views"
                }
            }
        }
        column.addView(skies)

        val more = Rows<Sky>(this)
        more.add("Style", look.style.run { "${background.label}, ${font.label}, ${size.label}" }, open = { go(Shown.STYLE) })
        more.add(
            "Place", look.place?.let { p -> listOf(p.name, p.detail).filter { it.isNotBlank() }.joinToString(", ") }
                ?: "Not chosen yet. The sun is somewhere.",
            open = { openPlace() },
        )
        column.addView(more, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        val buttons = LinearLayout(this)
        fun add(b: Button) = buttons.addView(b, LinearLayout.LayoutParams(0, dp(56), 1f))
        add(button("Duplicate") { edit(book.copy(look.id).id, "Copied. Change whatever you like.") })
        add(button("Rename") { askName() })
        add(button("Delete") { askDelete() })
        column.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        note(
            "To add the widget, long-press your home screen and choose Widgets, then Hippie Widgets, then a look. " +
                "Everything is worked out on this device. The app has no internet access. We prefer it out here.",
        )
        val app = Rows<Sky>(this)
        app.add("Settings", "Day and night, full version, credits", open = { go(Shown.SETTINGS) })
        column.addView(app, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
    }

    /** What belongs to the app and not to any one look. */
    private fun fillSettings() {
        heading("Day and night")
        choices(column, "This app's colors", DayNight.entries, { dayNight(this) }) { choose(it) }
        column.addView(TextView(this).apply {
            text = "Widgets keep their own themes."
            alpha = 0.85f
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        heading("App icon")
        val icons = AppIcon.entries.map { getDrawable(it.picture) }
        pictures(column, "App icon", AppIcon.entries, 56, { icons[it.ordinal] to Color.TRANSPARENT }, { icon ?: AppIcon.now(this) }) { icon = it }
        column.addView(TextView(this).apply {
            text = "It changes when you leave the app. Your home screen may take a moment to notice."
            alpha = 0.85f
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        heading("Full version")
        val card = Rows<Sky>(this)
        card.add("Coming soon", "Everything is free for now. Nothing to buy yet, so relax.")
        column.addView(card)

        heading("About")
        val about = Rows<Sky>(this)
        about.add("Credits and licenses", "Whose work this is built on", open = { go(Shown.CREDITS) })
        about.add("Privacy", "We know nothing about you. It's nicer this way.", open = { browse("https://hippie-widgets.novemberfork.io/privacy/") })
        about.add("Website", "hippie-widgets.novemberfork.io", open = { browse("https://hippie-widgets.novemberfork.io/") })
        about.add("Version", packageManager.getPackageInfo(packageName, 0).versionName.orEmpty())
        column.addView(about)
    }

    /** Words to tap, underlined, tall enough for a thumb. */
    private fun link(words: String, tapped: () -> Unit) = TextView(this).apply {
        text = words
        paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(48)
        setOnClickListener { tapped() }
    }

    /** Whose work this is built on. The licenses are the files that came with
     *  each, packed when the app is built. */
    private fun fillCredits() {
        fun credit(name: String, words: String, address: String? = null, vararg licenses: String) {
            heading(name)
            column.addView(TextView(this).apply { text = words })
            if (address != null) column.addView(link(address) { browse("https://$address") }, LinearLayout.LayoutParams(-2, -2))
            if (licenses.isEmpty()) return
            val small = TextView(this).apply {
                textSize = 12f
                setTextIsSelectable(true)
                visibility = View.GONE
            }
            column.addView(link("Read the license") {}.apply {
                setOnClickListener {
                    val opening = small.visibility != View.VISIBLE
                    if (opening && small.text.isEmpty()) small.text = licenses.joinToString("\n\n\n") { file ->
                        unwrapped(assets.open("licenses/$file.txt").bufferedReader().use { it.readText() })
                    }
                    small.visibility = if (opening) View.VISIBLE else View.GONE
                    text = if (opening) "Put the license away" else "Read the license"
                }
            }, LinearLayout.LayoutParams(-2, -2))
            column.addView(small)
        }
        column.addView(TextView(this).apply { text = "The sun and the moon did most of the work. These helped." })
        credit(
            "The sun", "The math for sunrise and sunset is from Omarchy, by David Heinemeier Hansson. MIT License.",
            "omarchy.org", "omarchy",
        )
        credit("The moon", "Worked out by Paul Schlyter's method, from \"How to compute planetary positions\".", "stjarnhimlen.se/comp/ppcomp.html")
        credit(
            "The towns", "From GeoNames, under CC BY 4.0. We cut the list down to about 238,000. Sorry if yours is missing.",
            "www.geonames.org",
        )
        column.addView(link("creativecommons.org/licenses/by/4.0") { browse("https://creativecommons.org/licenses/by/4.0/") }, LinearLayout.LayoutParams(-2, -2))
        credit(
            "The engine", "Rhino, by Mozilla, runs the astronomy. Mozilla Public License 2.0, with parts from Google's V8 and from Sun Microsystems " +
                "(no relation) under their own. We haven't changed it. Its source is here:",
            "github.com/mozilla/rhino/tree/Rhino1_7_15_Release", "rhino", "rhino-notice", "rhino-notice-tools",
        )
        credit("The rest", "Written in Kotlin, by JetBrains, whose standard library comes along. Apache License 2.0.", "kotlinlang.org", "apache")
    }

    /** The app can't go online, but a browser can. */
    private fun browse(address: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
        } catch (e: ActivityNotFoundException) {
            say("No browser here to open it with.")
        }
    }

    private fun fillSky() {
        val s = sky
        heading("Tapping goes through")
        val views = Rows<Face>(this) { order ->
            keep(look.reordered(s, order))
            marks.forEach { it() }
        }
        val examples = mutableMapOf<Face, Snapshot>()
        for (f in look.of(s).faces.map { it.face }) {
            val row = views.add(
                f.label, item = f, on = f in look.of(s).showing,
                flip = { on -> (f in look.of(s).showing) == on || accept(look.toggled(s, f)) },
            )
            marks += {
                val words = examples[f]?.example.orEmpty().ifEmpty { f.about }
                row.detail = if (look.of(s).showing.first() == f) "$words · shows first" else words
            }
        }
        column.addView(views)

        heading("Bottom line")
        val lines = Rows<Face>(this)
        val time = lines.add(if (s == Sky.SEASONS) "Daylight today, or the time" else "Current time", on = look.of(s).time, flip = { keep(look.lines(s, it, look.of(s).fact)); true })
        val noon = when (s) {
            Sky.SUN -> "Solar noon and other facts"
            Sky.MOON -> "Lunar noon and other facts"
            Sky.SEASONS -> "Change since yesterday, or days left"
        }
        val fact = lines.add(noon, on = look.of(s).fact, flip = { keep(look.lines(s, look.of(s).time, it)); true })
        column.addView(lines)
        marks += {
            // The sun's and moon's views say the same time; the seasons' don't.
            val said = if (s == Sky.SEASONS) s.faces.mapNotNull { examples[it] } else listOfNotNull(examples[Face.TIMES])
            if (said.isNotEmpty()) {
                time.detail = said.joinToString(" · ") { it.time }
                fact.detail = said.joinToString(" · ") { it.fact }
            }
        }

        // What each says right now, once it's worked out.
        val place = look.place ?: return
        val clock24 = DateFormat.is24HourFormat(this)
        hours24 = clock24
        val id = look.id
        thread(name = "hippie-widgets-examples") {
            val now = System.currentTimeMillis().toDouble()
            val found = runCatching {
                s.faces.associateWith { f -> SolarApp.withClock(this) { it.snapshot(place, s, f, now, hours24 = clock24) } }
            }.getOrNull() ?: return@thread
            main.post {
                if (screen != Shown.SKY || sky != s || look.id != id) return@post
                examples += found
                marks.forEach { it() }
            }
        }
    }

    private fun fillStyle() {
        addChoices(column, "Background", Background.entries, { it.background }) { s, v -> s.copy(background = v) }
        val colour = addChoices(column, "Text color", InkColor.entries, { it.ink }) { s, v -> s.copy(ink = v) }
        // A theme's own card has its own text; off it, the wallpaper decides.
        marks += {
            val themed = look.style.colors != null && look.style.background == Background.SOLID
            colour.visibility = if (themed) View.GONE else View.VISIBLE
        }
        addChoices(column, "Font", TextFont.entries, { it.font }) { s, v -> s.copy(font = v) }
        addChoices(column, "Text size", TextScale.entries, { it.size }) { s, v -> s.copy(size = v) }
        val wave = addChoices(column, "Wave", Shading.entries, { it.shading }) { s, v -> s.copy(shading = v) }
        addChoices(column, "Line", LineKind.entries, { it.line }) { s, v -> s.copy(line = v) }
        addChoices(column, "Color fade", Fade.entries, { it.fade }) { s, v -> s.copy(fade = v) }
        column.addView(TextView(this).apply {
            text = "Dot"
            alpha = 0.85f
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        val suns = Dot.entries.map { it.picture?.let { p -> getDrawable(p) } }
        pictures(column, "Dot", Dot.entries, 36, { dot ->
            // On the look's own card, where it's going.
            val ink = look.style.resolveInk(applicationContext)
            (suns[dot.ordinal] ?: InsetDrawable(GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ink.theme?.dot ?: ink.ink)
            }, dp(13))) to ink.paper
        }, { look.style.dot }) { dot ->
            keep(look.copy(style = look.style.copy(dot = dot)))
            // The moon's wave would show no difference.
            if ((tried ?: look.opening()).sky == Sky.MOON) listOf(Sky.SUN, Sky.SEASONS).firstOrNull { look.of(it).on }?.let {
                tried = look.open(it)
                redraw()
            }
        }
        column.addView(TextView(this).apply {
            text = "For the sun and the seasons. The moon keeps its plain dot."
            alpha = 0.85f
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        marks += {
            wave.visibility = if (look.style.shades) View.VISIBLE else View.GONE
        }
    }

    /** Every colour of the look's own theme. The preview stays in sight. */
    private fun fillCustom() {
        fun custom() = look.style.custom ?: Custom.of(Theme.PLAIN)
        fun wear(c: Custom, widgets: Boolean = true) = keep(look.copy(style = look.style.copy(theme = Theme.CUSTOM, custom = c)), widgets)
        var part = 0
        opened = custom()
        val wallpaper = wallpaperColor(this)
        fun wall() = wallpaper?.let { Custom.Wall(it, look.style.background.opacity) }?.takeIf { it.opacity < 1f }
        // The text as it's drawn: Style can have set another colour for it.
        fun drawn() = custom().let { if (look.style.background == Background.SOLID || look.style.ink == InkColor.AUTO) it else it.copy(ink = look.style.resolveInk(this).ink) }
        fun ownText() = keep(look.copy(style = look.style.copy(ink = InkColor.AUTO)), widgets = false)

        heading("Start from")
        val (starts, _) = themeRow(Theme.entries.filter { it != Theme.CUSTOM }, "Start from")

        heading("Colors")
        val swatches = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(swatches)
        val name = TextView(this).apply { alpha = 0.85f }
        column.addView(name, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        lateinit var paint: () -> Unit
        // Dragging shows on the preview, and on the widgets once let go.
        val picker = ColorPicker(this) { color, done ->
            if (part == TEXT && look.style.ink != InkColor.AUTO) ownText()
            custom().let { c -> wear(c.parts()[part].with(c, color), widgets = done) }
            paint()
        }
        column.addView(picker)

        val layers = LinearLayout(this)
        val add = button("Add a layer") { wear(custom().withLayer()); part = custom().parts().indexOfLast { it.label.startsWith("Layer") }; paint() }
        val remove = button("Remove layer") {
            val layer = part - FIRST_LAYER
            ask(custom().losesLayer(layer), "Remove layer ${layer + 1}? Its color goes with it.", "Remove") {
                wear(custom().without(layer))
                part = part.coerceAtMost(FIRST_LAYER + custom().layers.size - 1)
                paint()
            }
        }
        val shade = button("Shading") {
            ask(custom().losesShading, "Remove the shading? Its color goes with it.", "Remove") {
                wear(custom().let { if (it.fill == null) it.withShading() else it.copy(fill = null) })
                part = if (custom().fill == null) FIRST_LAYER else FIRST_LAYER + 1
                paint()
            }
        }
        for (b in listOf(add, remove)) layers.addView(b, LinearLayout.LayoutParams(0, dp(56), 1f))
        column.addView(layers, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        column.addView(shade, LinearLayout.LayoutParams(-1, dp(56)))
        fun allow(b: Button, on: Boolean) {
            b.isEnabled = on
            b.alpha = if (on) 1f else 0.4f
        }

        // A see-through look shows little of its card, or none.
        val clear = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val why = TextView(this)
        clear.addView(why, LinearLayout.LayoutParams(0, -2, 1f))
        clear.addView(button("Show the card") {}, LinearLayout.LayoutParams(-2, dp(56)).apply { marginStart = dp(8) })
        picker.under.addView(clear)

        val trouble = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val what = TextView(this).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; setTypeface(typeface, Typeface.BOLD) }
        trouble.addView(what, LinearLayout.LayoutParams(0, -2, 1f))
        trouble.addView(button("Fix it for me") {}, LinearLayout.LayoutParams(-2, dp(56)).apply { marginStart = dp(8) })
        picker.under.addView(trouble)

        val days = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(days, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        note("Dotted lines, color fades and suns for the dot are under Style. They go with any colors.")

        fun swatch(row: LinearLayout, at: Int, words: String, p: Custom.Part, color: Int) = row.addView(TextView(this).apply {
            text = words
            gravity = Gravity.CENTER
            minHeight = dp(48)
            isSelected = at == part
            contentDescription = "Color: ${p.label}"
            setTextColor(Custom.textFor(color))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(color)
                setStroke(dp(if (at == part) 4 else 1), getColor(R.color.ink))
            }
            setOnClickListener { part = at; paint() }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (row.childCount > 0) marginStart = dp(6) })

        paint = {
            val c = custom()
            val parts = c.parts()
            part = part.coerceIn(parts.indices)
            swatches.removeAllViews()
            // The card, text and dot, and then the wave.
            for (few in listOf(0 until FIRST_LAYER, FIRST_LAYER until parts.size)) {
                val row = LinearLayout(this)
                for (i in few) swatch(row, i, if (c.layers.size > 1 && i >= FIRST_LAYER) "${i - FIRST_LAYER + 1}" else parts[i].label, parts[i], parts[i].color(c))
                swatches.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            }
            name.text = parts[part].label
            picker.show(parts[part].color(c))
            val picked = part >= FIRST_LAYER && c.layers.size > 1
            allow(add, c.layers.size < Custom.MOST)
            allow(remove, picked)
            remove.text = if (picked) "Remove layer ${part - FIRST_LAYER + 1}" else "Remove a layer"
            val behind = look.style.background
            clear.visibility = if (part == 0 && behind != Background.SOLID) View.VISIBLE else View.GONE
            why.text = if (behind == Background.NONE) "This look's background is None, so its card doesn't show. That's your wallpaper's color behind it."
                else "This look's background is ${behind.label}, so your wallpaper shows through the card."
            shade.visibility = if (c.layers.size == 1) View.VISIBLE else View.GONE
            shade.text = if (c.fill == null) "Add shading" else "Remove shading"
            // Not every wallpaper says what color it is.
            val problems = if (behind != Background.SOLID && wallpaper == null) emptyList() else drawn().problems(wall())
            trouble.visibility = if (problems.isEmpty()) View.GONE else View.VISIBLE
            problems.joinToString(" ").let { if (what.text.toString() != it) what.text = it }
        }
        fun daysRow() {
            days.removeAllViews()
            days.visibility = if (look.style.background == Background.NONE && !custom().changes) View.GONE else View.VISIBLE
            days.addView(Rows<Sky>(this).apply {
                add("Card follows the day", "Its own color by day, others at sunrise, sunset and night", on = custom().changes) { on ->
                    if (custom().changes != on) { wear(custom().copy(changes = on)); paint() }
                    true
                }
            })
        }
        clear.getChildAt(1).setOnClickListener { keep(look.copy(style = look.style.copy(background = Background.SOLID))); paint(); daysRow() }
        // What fixing or starting over changes has a switch to put right too.
        trouble.getChildAt(1).setOnClickListener {
            val c = drawn()
            val fixed = c.fixed(wall())
            val stops = if (c.changes && !fixed.changes) " The card will stop following the day." else ""
            val what = c.fixes(wall()).joinToString(" and ") { it.lowercase() }
            val gets = if (what.isEmpty()) "" else " This picks a new color for the $what."
            ask(true, "Fix it?$gets$stops", "Fix it") { ownText(); wear(fixed); paint(); daysRow() }
        }
        starts.forEach { (theme, chip) -> chip.setOnClickListener {
            ask(custom().handMade, "Start over from ${theme.label}? The colors you made here will be gone. To keep them, duplicate this look first.", "Start over") {
                wear(Custom.of(theme)); part = 0; paint(); daysRow()
            }
        } }
        paint()
        daysRow()
    }

    private fun fillPlace() {
        val place = look.place ?: return
        heading("This look is set to")
        val card = Rows<Sky>(this)
        card.add(place.name, place.detail, open = { openSearch() }, action = "Change")
        column.addView(card)
    }

    private fun fillSearch() {
        searchNote = TextView(this).apply {
            textSize = 16f
            text = look.place?.let { "Set to ${it.name} until you pick another." } ?: "No place for this look yet. The sun is somewhere."
            column.addView(this)
        }
        search = EditText(this).apply {
            hint = "Town, or latitude, longitude"
            setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = onQuery(s?.toString() ?: "")
            })
            column.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        results = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            column.addView(this)
        }
        column.addView(
            button("Use this device's location") { useDeviceLocation(look.id) },
            LinearLayout.LayoutParams(-2, dp(56)).apply { topMargin = dp(12) },
        )
    }

    /** Keeps a change to what's on, or says why not. */
    private fun accept(edited: Look?): Boolean {
        if (edited == null) {
            say("One has to stay on. It gets lonely out there.")
            return false
        }
        keep(edited)
        marks.forEach { it() }
        return true
    }

    private fun edit(id: Int, message: String = "") {
        book.editing = id
        go(Shown.LOOK, message)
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
                go(Shown.LOOK)
            }
            .setNegativeButton("Cancel", null)
            .show()
            // A stray tap beside it would lose the name.
            .setCanceledOnTouchOutside(false)
    }

    private fun askDelete() {
        val doomed = look
        val next = book.looks().firstOrNull { it.id != doomed.id }
        if (next == null) {
            say("This is your last look. It stays.")
            return
        }
        AlertDialog.Builder(this)
            .setMessage("Delete \"${doomed.name}\"? The sun won't mind. Widgets using it will switch to \"${next.name}\".")
            .setPositiveButton("Delete") { _, _ ->
                book.delete(doomed.id)
                edit(next.id)
                SolarWidget.refreshAll(this)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun mark(chip: TextView, on: Boolean) {
        chip.isSelected = on
        chip.setTextColor(getColor(if (on) R.color.card else R.color.ink))
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(if (on) getColor(R.color.ink) else Color.TRANSPARENT)
            setStroke(dp(1), getColor(R.color.ink))
        }
    }

    /** One look setting: its name, and a row of choices with the current one
     *  filled in. Picking one redraws the preview and the widgets. */
    private fun <T : Choice> addChoices(
        column: LinearLayout, name: String, options: List<T>, current: (Style) -> T, with: (Style, T) -> Style,
    ): View = choices(column, name, options, { current(look.style) }) { keep(look.copy(style = with(look.style, it))) }

    /** The same for anything that is one of a few. */
    private fun <T : Choice> choices(
        column: LinearLayout, name: String, options: List<T>, current: () -> T, pick: (T) -> Unit,
    ): View {
        val setting = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(setting, LinearLayout.LayoutParams(-1, -2))
        setting.addView(TextView(this).apply {
            text = name
            alpha = 0.85f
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
        fun markAll() = chips.forEachIndexed { i, chip -> mark(chip, options[i] == current()) }
        marks += ::markAll
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener {
                pick(options[i])
                marks.forEach { it() }
            }
            row.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(6) })
        }
        setting.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        return setting
    }

    /** A row of pictures to pick from, which scrolls. `picture` is one, and
     *  the colour behind it. */
    private fun <T : Choice> pictures(
        column: LinearLayout, name: String, options: List<T>, size: Int,
        picture: (T) -> Pair<Drawable?, Int>, current: () -> T, pick: (T) -> Unit,
    ) {
        val row = LinearLayout(this)
        val scroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        val views = options.map { option ->
            ImageView(this).apply {
                contentDescription = "$name: ${option.label}"
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setOnClickListener {
                    pick(option)
                    marks.forEach { it() }
                }
                row.addView(this, LinearLayout.LayoutParams(dp(size + 16), dp(size + 16)).apply { marginEnd = dp(8) })
            }
        }
        marks += {
            views.forEachIndexed { i, view ->
                val on = options[i] == current()
                val (drawn, behind) = picture(options[i])
                view.isSelected = on
                view.setImageDrawable(drawn)
                view.background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(behind)
                    setStroke(dp(if (on) 4 else 1), getColor(R.color.ink))
                }
                if (on) view.post {
                    if (view.left < scroller.scrollX || view.right > scroller.scrollX + scroller.width) scroller.smoothScrollTo(view.left - dp(24), 0)
                }
            }
        }
        column.addView(scroller, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    /** The themes, each shown in its own colours, in a row that scrolls. */
    private fun addThemes(column: LinearLayout) {
        val (chips, scroller) = themeRow(Theme.entries, "Theme")
        for ((theme, chip) in chips) chip.setOnClickListener {
            if (theme == Theme.CUSTOM) { openCustom(); return@setOnClickListener }
            // Start with the theme's own text colour.
            val ink = if (theme == Theme.PLAIN) look.style.ink else InkColor.AUTO
            keep(look.copy(style = look.style.copy(theme = theme, ink = ink)))
            marks.forEach { it() }
        }
        marks += {
            for ((theme, chip) in chips) {
                val on = theme == look.style.theme
                chip.isSelected = on
                dress(chip, theme, on)
                // Bring the look's theme into view, wherever it is in the row.
                if (on) chip.post {
                    if (chip.left < scroller.scrollX || chip.right > scroller.scrollX + scroller.width) scroller.smoothScrollTo(chip.left - dp(24), 0)
                }
            }
        }
    }

    /** The first time, it starts as whatever the look has on. */
    private fun openCustom() {
        val s = look.style
        keep(look.copy(style = s.copy(theme = Theme.CUSTOM, ink = InkColor.AUTO, custom = s.custom ?: Custom.of(s.theme))))
        go(Shown.CUSTOM)
    }

    private fun dress(chip: TextView, theme: Theme, on: Boolean) {
        val colors = if (theme == Theme.CUSTOM) look.style.custom?.colors else theme.colors
        chip.setTextColor(colors?.ink ?: getColor(R.color.ink))
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(colors?.paper ?: getColor(R.color.page))
            setStroke(dp(if (on) 4 else 1), getColor(R.color.ink))
        }
    }

    private fun themeRow(themes: List<Theme>, name: String): Pair<List<Pair<Theme, TextView>>, HorizontalScrollView> {
        val row = LinearLayout(this)
        val scroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        val chips = themes.map { theme ->
            theme to TextView(this).apply {
                text = theme.label
                gravity = Gravity.CENTER
                minHeight = dp(56)
                setPadding(dp(16), 0, dp(16), 0)
                contentDescription = "$name: ${theme.label}"
                dress(this, theme, false)
                row.addView(this, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
            }
        }
        column.addView(scroller, LinearLayout.LayoutParams(-1, -2))
        return chips to scroller
    }

    /** `aloud` tells a screen reader what it shows now. */
    private fun redraw(aloud: Boolean = false) {
        val width = preview.width.takeIf { it > 0 } ?: (resources.displayMetrics.widthPixels - dp(48))
        if (preview.visibility != View.VISIBLE) return
        val height = previewHeight()
        val showing = tried ?: look.opening()
        // A slow drawing of an earlier look mustn't land on top of this one.
        val seq = ++drawSeq
        drawnAt = SystemClock.uptimeMillis()
        thread(name = "hippie-widgets-preview") {
            val picture = drawShowing(applicationContext, showing, width, height, noPlace = "Tap Place below to choose a town")
            val backdrop = backdrop(showing.look)
            main.post {
                if (seq != drawSeq) return@post
                preview.setImageBitmap(picture.pictures.first())
                preview.contentDescription = picture.words
                if (aloud) preview.announceForAccessibility(picture.words)
                preview.background = backdrop
                drawn = true
                // The first is drawn before the screen is laid out.
                if (preview.width > 0 && preview.width != width) redraw()
            }
        }
    }

    /** The same tap areas as the widget: the switch in the header's right
     *  corner, the wave below it. */
    private fun onPreviewTouch(v: View, e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_UP) return true
        val density = resources.displayMetrics.density
        val buttonsHigh = Renderer.HEADER_DP * density
        val toggle = Renderer.TOGGLE_DP * density
        val now = tried ?: look.opening()
        // Counting from the right-hand button.
        val fromRight = floor((v.width - Renderer.RIGHT_DP * density - e.x) / toggle).toInt()
        val sky = now.buttons.asReversed().getOrNull(maxOf(0, fromRight))
        when {
            e.y >= buttonsHigh -> tapWave()
            sky != null -> tried = now.skyTapped(sky)
            else -> { openPlace(); return true }
        }
        redraw()
        return true
    }

    private fun tapWave() {
        val now = tried ?: look.opening()
        val next = now.waveTapped()
        if (next == now) say("Only one view is on, so tapping does nothing. Restful.")
        tried = next
    }

    /** The preview's tap areas, as actions for a screen reader, which can't
     *  tell parts of a picture apart. */
    private val previewReader = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            val now = tried ?: look.opening()
            if (now.waveTapped() != now) {
                info.addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, "show ${now.waveTapped().face.label}"))
            }
            now.buttons.zip(SKY_ACTIONS).forEach { (sky, action) ->
                if (sky != now.sky) info.addAction(AccessibilityAction(action, "Switch to ${sky.label}"))
            }
            info.addAction(AccessibilityAction(R.id.tap_place, if (look.place == null) "Choose a place" else "Open place"))
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
            if (action == R.id.tap_place) { openPlace(); return true }
            val now = tried ?: look.opening()
            val sky = now.buttons.getOrNull(SKY_ACTIONS.indexOf(action)) ?: return super.performAccessibilityAction(host, action, args)
            tried = now.skyTapped(sky)
            redraw(aloud = true)
            return true
        }
    }

    /** Saves an edited look, and redraws the preview and the widgets. While a
     *  slider moves, only the preview, and not at every step. */
    private fun keep(edited: Look, widgets: Boolean = true) {
        val before = look
        book.save(edited)
        // Follow a change to what it shows; otherwise stay where taps led.
        val kept = tried?.takeIf { before.skies == edited.skies }
        tried = when {
            kept != null -> kept.copy(look = look)
            screen == Shown.SKY && look.of(sky).on -> look.open(sky)
            else -> null
        }
        if (!widgets) {
            if (!waiting) main.postDelayed(slowly, 80)
            waiting = true
            return
        }
        main.removeCallbacks(slowly)
        waiting = false
        redraw()
        SolarWidget.refreshAll(this)
    }

    private var waiting = false
    private val slowly = Runnable { waiting = false; redraw() }

    private fun onQuery(query: String) {
        val seq = ++searchSeq
        val q = query.trim()
        if (q.isEmpty()) { showResults(emptyList(), q); return }
        thread {
            val found = SolarApp.towns(this).search(q)
            main.post { if (seq == searchSeq) showResults(found, q) }
        }
    }

    private fun showResults(places: List<Place>, query: String) {
        val list = results ?: return
        list.removeAllViews()
        if (places.isEmpty() && query.isNotEmpty()) list.addView(TextView(this).apply {
            text = "Never heard of it. Try a bigger town nearby, or its latitude and longitude, like 36.85, -75.98."
            alpha = 0.85f
            setPadding(0, dp(10), 0, dp(10))
        })
        for (p in places) {
            list.addView(TextView(this).apply {
                text = if (p.detail.isNotBlank()) "${p.name}  ·  ${p.detail}" else p.name
                textSize = 16f
                setPadding(0, dp(10), 0, dp(10))
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { pick(p, look.id) }
            })
        }
    }

    private fun leaveSearch() {
        val box = search ?: return
        box.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(box.windowToken, 0)
    }

    /** Gives a look its place. A location can take a while to arrive, so the
     *  look is the one it was asked for, which may not be the one open now. */
    private fun pick(place: Place, id: Int) {
        val target = book.looks().firstOrNull { it.id == id } ?: return
        keep(target.copy(place = place))
        if (id != look.id) return
        if (screen == Shown.SEARCH || screen == Shown.PLACE) go(Shown.PLACE)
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
        if (provider == null) {
            say(id, "This device has no location to offer. Search for a town instead.")
            return
        }
        say(id, "Finding this device. It can't have gone far.")
        // Some devices (a Wi-Fi tablet without a network location service)
        // never answer, so give up after a while.
        val cancel = android.os.CancellationSignal()
        var answered = false
        main.postDelayed({
            if (!answered) {
                answered = true
                cancel.cancel()
                say(id, "This device didn't share a location. Search for a town instead.")
            }
        }, 15_000)
        fun answer(loc: Location?) {
            if (answered) return
            answered = true
            if (loc != null) pickLocation(loc, id) else say(id, "No location found. Search for a town instead.")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lm.getCurrentLocation(provider, cancel, mainExecutor) { answer(it) }
            return
        }
        // Before Android 11 all four had to be there.
        val listener = object : LocationListener {
            override fun onLocationChanged(loc: Location) = answer(loc)
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) = answer(null)
        }
        cancel.setOnCancelListener { lm.removeUpdates(listener) }
        @Suppress("DEPRECATION")
        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
    }

    /** How finding the location is going, while its look is still open. */
    private fun say(id: Int, text: String) {
        if (id == look.id) searchNote?.text = text
    }

    private fun pickLocation(loc: Location, id: Int) {
        thread {
            val towns = SolarApp.towns(this)
            val zone = towns.zoneAt(loc.latitude, loc.longitude, TimeZone.getDefault().id)
            val here = towns.at(loc.latitude, loc.longitude).copy(zone = zone)
            main.post { if (!isDestroyed) pick(here, id) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val id = if (locating != 0) locating else look.id
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) useDeviceLocation(id)
        else say(id, "No location, then. Fair enough. Search for a town instead.")
    }

    private companion object {
        /** The ☀ ☾ ◔ buttons, by the ids of the widget's own. */
        val SKY_ACTIONS = listOf(R.id.tap_first, R.id.tap_second, R.id.tap_third)
    }
}

/** Where the text's colour is among a Custom's parts, and where the wave's start. */
private const val TEXT = 1
private const val FIRST_LAYER = 3
