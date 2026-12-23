package io.novemberfork.hippiewidgets

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.Instrumentation
import android.app.UiAutomation
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import io.novemberfork.hippiewidgets.core.Background
import io.novemberfork.hippiewidgets.core.Custom
import io.novemberfork.hippiewidgets.core.DayNight
import io.novemberfork.hippiewidgets.core.Dot
import io.novemberfork.hippiewidgets.core.Face
import io.novemberfork.hippiewidgets.core.Fade
import io.novemberfork.hippiewidgets.core.InkColor
import io.novemberfork.hippiewidgets.core.LineKind
import io.novemberfork.hippiewidgets.core.Look
import io.novemberfork.hippiewidgets.core.Own
import io.novemberfork.hippiewidgets.core.Place
import io.novemberfork.hippiewidgets.core.Sky
import io.novemberfork.hippiewidgets.core.Style
import io.novemberfork.hippiewidgets.core.Theme
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Walks through the app on an emulator as a person would, with real touches,
 * and hosts real widgets as a launcher does. It leaves a picture of every
 * screen, and what a screen reader finds there, in files/tour. It is in the
 * test APK alone. android/tools/emulator-tour.sh runs it.
 *
 * It wipes the app's settings first, so don't point it at a phone in use.
 */
class Tour : Instrumentation() {
    private val app: Context get() = targetContext
    private val ui: UiAutomation get() = uiAutomation
    private val folder by lazy { File(app.filesDir, "tour").apply { deleteRecursively(); mkdirs() } }
    private val woodstock = Place("Woodstock", "New York, United States", 42.0409, -74.1182, "America/New_York")
    private var checks = 0

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        super.onStart()
        val failure = runCatching { tour() }.exceptionOrNull()
        val words = failure?.let { e -> StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString() }
        if (words != null) {
            Log.e(TAG, words)
            runCatching { shot("failed") }
        }
        finish(
            if (failure == null) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString("stream", if (words == null) "\nTOUR OK, $checks checks\n" else "\nTOUR FAILED\n$words\n") },
        )
    }

    private fun tour() {
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
        app.getSharedPreferences("hippie-widgets", Context.MODE_PRIVATE).edit().clear().commit()
        val book = lookBook(app)

        // As it is when first opened, before there's a place.
        val fresh = open(DayNight.DAY)
        shot("first-open")
        close(fresh)

        book.save(book.look(1).copy(place = woodstock, style = Style(theme = Theme.entries[1])))
        for (dress in listOf(DayNight.DAY, DayNight.NIGHT)) screens(dress.name.lowercase(), open(dress))
        edits()
        customs()
        apart()
        steady()
        backs()
        widgets()
        icons()
    }

    // ---- The app's screens

    private fun open(dress: DayNight): Activity {
        keepDayNight(app, dress)
        val intent = Intent(app, LooksActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return startActivitySync(intent).also { settle() }
    }

    private fun close(activity: Activity) {
        runOnMainSync { activity.finish() }
        settle()
    }

    private fun screens(dress: String, activity: Activity) {
        shot("$dress-main")
        tap("Settings"); shot("$dress-settings")
        tap("Credits and licenses"); shot("$dress-credits")
        tap("Read the license"); shot("$dress-credits-license")
        tap("Back from Credits"); tap("Back from Settings")
        for (sky in lookBook(app).look(1).skies.map { it.sky.label }) {
            tap(sky); SystemClock.sleep(1500); shot("$dress-${sky.lowercase()}")
            tap("Back from $sky")
        }
        tap("Style"); shot("$dress-style"); tap("Back from Style")
        tap("Place"); shot("$dress-place")
        tap("Change"); type("Tokyo"); find("Tokyo", part = true); settle(); shot("$dress-search")
        tap("Back from Change place"); tap("Back from Place")
        tap("Rename"); shot("$dress-rename"); tap("Cancel", anyCase = true)
        tap("Duplicate"); shot("$dress-duplicate")
        tap("Delete"); shot("$dress-delete"); tap("Delete", anyCase = true, last = true)
        check("the copy is deleted", lookBook(app).looks().size == 1)
        close(activity)
    }

    /** The phone's own Back goes up one screen at a time, then leaves. */
    private fun backs() {
        val activity = open(DayNight.DAY)
        fun back() { ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); settle() }
        tap("Settings"); tap("Credits and licenses")
        back(); find("Back from Settings")
        back(); find("Rename")
        check("still open", !activity.isFinishing && !activity.isDestroyed)
        tap("Place"); tap("Change"); back(); runCatching { nodes().first { it.contentDescription == "Back from Change place" } }.onSuccess { back() }
        find("Back from Place"); back(); find("Rename"); back()
        until("Back leaves the app") { !activity.hasWindowFocus() }
        runOnMainSync { activity.finish() }
        settle()
    }

    /** Someone's own colours, from a theme, a slider and a code. */
    private fun customs() {
        val book = lookBook(app)
        fun own() = book.look(1).style.palette!!.colors
        val before = book.look(1).style
        val skies = book.look(1).skies
        val activity = open(DayNight.DAY)
        tap("Make your own colors")
        check("it starts as the theme it had", own() == Custom.of(before.theme) && book.look(1).style.theme == Theme.CUSTOM)
        shot("custom")
        tap("Start from: Rainbow")
        check("it starts over", own() == Custom.of(Theme.RAINBOW))
        shot("custom-rainbow")
        check("no eighth layer", !find("Add a layer").isEnabled)
        check("no layer picked to remove", !find("Remove a layer").isEnabled)
        tap("Color: Layer 2")
        tap("Remove layer 2")
        shot("custom-ask-layer")
        tap("Cancel", anyCase = true)
        check("still there", own() == Custom.of(Theme.RAINBOW))
        tap("Remove layer 2"); tap("Remove", anyCase = true)
        check("room for another", find("Add a layer").isEnabled)
        check("a layer less", own().layers == Custom.of(Theme.RAINBOW).layers.filterIndexed { i, _ -> i != 1 })
        tap("Add a layer")
        check("and one more", own().layers.size == 7)
        tap("Color: Card")
        type("FFFFFF")
        settle()
        check("a code sets the card", own().paper == 0xFFFFFFFF.toInt())
        find("Fix it for me")
        shot("custom-trouble")
        tap("Fix it for me")
        shot("custom-ask-fix")
        tap("Fix it", anyCase = true)
        check("and it can be fixed", own().problems().isEmpty())
        shot("custom-fixed")
        // Halfway along a slider.
        tap("Brightness", kind = "SeekBar")
        check("a slider sets the card", own().paper and 0xFF in 0x70..0x90)
        shot("custom-slider")
        val mine = own()
        tap("Start from: Almanac")
        shot("custom-ask-start")
        tap("Cancel", anyCase = true)
        check("nothing is lost by a stray tap", own() == mine)
        tap("Start from: Almanac"); tap("Start over", anyCase = true)
        check("unless it's meant", own() == Custom.of(Theme.ALMANAC))
        tap("Color: Line")
        check("the last one stays", !find("Remove a layer").isEnabled)
        tap("Remove shading")
        if (own().losesShading) tap("Remove", anyCase = true)
        check("no shading", own().fill == null)
        tap("Add shading")
        shot("custom-line")
        tap("Back from My colors")
        // Without a card, it says so, and can bring it back.
        tap("Style")
        tap("Card follows the day", kind = "Switch")
        check("the card follows the day", book.look(1).style.changes)
        tap("Card follows the day", kind = "Switch")
        tap("Background: None"); tap("Back from Style")
        tap("Edit colors")
        shot("custom-no-card")
        // The dark text it has can't be read on a dark wallpaper, if Android says that it's dark.
        val wall = wallpaperColor(app)?.let { Custom.Wall(it, 0f) }
        if (wall != null && own().problems(wall).isNotEmpty()) {
            tap("Fix it for me"); tap("Fix it", anyCase = true)
            check("the text shows on the wallpaper", own().problems(wall).isEmpty())
            shot("custom-wall-fixed")
        }
        tap("Show the card")
        check("the card is back", book.look(1).style.background == Background.SOLID)
        tap("Back from My colors")
        find("Edit colors")
        shot("custom-row")
        tap("Theme: Sunset Van")
        check("a theme again, with the colours kept", book.look(1).style.theme == Theme.SUNSET_VAN && book.palettes().size == 1)
        // On the moon alone, under another name, then gone.
        tap("Moon"); tap("Same as the rest", kind = "Switch"); tap("Moon theme: My colors"); tap("Edit colors")
        tap("Rename"); type("Bus"); tap("Save", anyCase = true)
        find("Back from Bus"); shot("palette")
        tap("Duplicate"); find("Back from Bus copy")
        check("the moon wears the copy", book.look(1).styleOf(Sky.MOON).themeName == "Bus copy" && book.palettes().size == 2)
        tap("Delete"); shot("palette-delete"); tap("Delete", anyCase = true, last = true)
        find("Back from Moon")
        check("and is plain without it", book.look(1).styleOf(Sky.MOON).theme == Theme.PLAIN && book.palettes().map { it.name } == listOf("Bus"))
        shot("palette-row")
        close(activity)
        tapDark()
        book.save(book.look(1).copy(style = before, skies = skies))
    }

    private fun tapDark() {
        val activity = open(DayNight.NIGHT)
        tap("Theme: Bus"); tap("Edit colors")
        shot("custom-night")
        close(activity)
    }

    /** Nothing but a tap on the view changes which view is shown. */
    private fun steady() {
        val book = lookBook(app)
        val before = book.look(1)
        val activity = open(DayNight.DAY)
        fun said() = nodes().mapNotNull { it.contentDescription?.toString() }.first { it.startsWith("Woodstock. ") }.removePrefix("Woodstock. ")
        fun still(after: String) = check("still on the moon's countdown after $after", said().startsWith("Moon, Countdown."))
        fun wave(right: Float) {
            // The switch is in the corner; the rest of the wave steps through.
            val on = Rect().also { r -> nodes().first { n -> n.contentDescription?.toString() == "Woodstock. ${said()}" }.getBoundsInScreen(r) }
            if (right > 0) touch(on.right - right * density, on.top + 14 * density) else touch(on.exactCenterX(), on.exactCenterY())
            settle()
        }
        wave(28f); wave(0f)
        still("switching to it")
        tap("Theme: Rainbow"); still("a theme")
        tap("Style"); still("opening Style")
        for (name in listOf("Dot: No glasses", "Background: Glass", "Font: Mono", "Text size: 12", "Line: Dotted", "Dot: Sunrise glasses", "Dot: Sunset glasses")) { tap(name); still(name) }
        shot("steady-moon")
        tap("Card follows the day", kind = "Switch"); still("a switch")
        wave(28f + 44f); check("the sun, when asked", said().startsWith("Sun, "))
        shot("steady-sun")
        wave(28f); wave(0f); tap("Back from Style"); still("coming back")
        tap("Moon"); still("the moon's page")
        tap("Same as the rest", kind = "Switch"); still("setting it apart")
        tap("Moon theme: Almanac"); still("its own theme"); tap("Moon dot: No glasses"); still("its own dot")
        wave(28f + 44f); find("Back from Sun"); shot("steady-page")
        tap("Back from Sun"); wave(28f); wave(0f); still("the main page again")
        tap("Theme: Lava Lamp"); still("a theme for it alone")
        check("which only it has", book.look(1).let { it.styleOf(Sky.MOON).theme == Theme.LAVA_LAMP && it.style.theme == Theme.RAINBOW })
        shot("steady-own")
        close(activity)
        book.save(before)
    }

    /** One view in a theme of its own, and back. */
    private fun apart() {
        val book = lookBook(app)
        val before = book.look(1)
        val activity = open(DayNight.DAY)
        tap("Theme: Rainbow"); tap("Moon")
        tap("Same as the rest", kind = "Switch")
        check("the moon starts out as the rest", book.look(1).of(Sky.MOON).own == Own(Theme.RAINBOW, before.style.dot))
        tap("Moon theme: Field Notes"); tap("Moon dot: Sunset glasses")
        check("then has its own", book.look(1).styleOf(Sky.MOON).let { it.theme == Theme.FIELD_NOTES && it.dot == Dot.SUNSET })
        check("and the sun keeps the rest's", book.look(1).styleOf(Sky.SUN).theme == Theme.RAINBOW)
        shot("own-moon")
        tap("Back from Moon")
        shot("own-main")
        tap("Moon"); tap("Same as the rest", kind = "Switch")
        check("all the same again", book.look(1).styleOf(Sky.MOON) == book.look(1).style)
        close(activity)
        book.save(before)
    }

    /** The icon picked is the one launchers get, once the app is left. */
    private fun icons() {
        fun opens() = app.packageManager.getLaunchIntentForPackage(app.packageName)?.component
        check("starts with the first icon", AppIcon.now(app) == AppIcon.SUNSET && opens() == AppIcon.SUNSET.component(app))
        for (icon in listOf(AppIcon.SUNRISE_STRIPES, AppIcon.MOON, AppIcon.FLOWER_STRIPES, AppIcon.HEADBAND, AppIcon.SUNSET)) {
            val activity = open(DayNight.DAY)
            tap("Settings")
            tap("App icon: ${icon.label}")
            check("not while it's open", AppIcon.now(app) != icon)
            shot("icon-${icon.name.lowercase()}")
            // Android tells everyone up to ten seconds later, and a tap made
            // just then can be lost.
            val told = CountDownLatch(1)
            val ear = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.data?.schemeSpecificPart == app.packageName) told.countDown()
                }
            }
            app.registerReceiver(ear, IntentFilter(Intent.ACTION_PACKAGE_CHANGED).apply { addDataScheme("package") })
            close(activity)
            told.await(15, TimeUnit.SECONDS)
            app.unregisterReceiver(ear)
            until("the icon is ${icon.label}") { AppIcon.now(app) == icon && opens() == icon.component(app) }
        }
    }

    /** The sky where the sun skips days, cards too short for everything, and
     *  a widget for each way the phone can be held. */
    private fun edges(from: Look) {
        val book = lookBook(app)
        val north = book.copy(from.id).copy(place = Place("Tromsø", "", 69.65, 18.96, "Europe/Oslo"), style = Style(theme = Theme.entries[1]))
        book.save(north)
        val sun = place(north.id, 16, 60, 340, 170)
        val moon = place(north.id, 16, 250, 340, 170)
        press(moon, R.id.tap_second, "Moon, Times.")
        val short = place(from.id, 16, 440, 180, 100)
        shot("edges")
        check("the far north has words", !words(sun).contains("Couldn't") && words(sun).contains("Tromsø. Sun, Times."))

        val before = words(sun)
        app.sendBroadcast(Intent(app, SolarWidget::class.java).setAction(SolarWidget.ACTION_WAVE).putExtra(SolarWidget.EXTRA_WIDGET, 987654))
        settle()
        check("a tap for no widget changes nothing", words(sun) == before && lookBook(app).showing(987654).face == Face.TIMES)

        val manager = AppWidgetManager.getInstance(app)
        manager.updateAppWidgetOptions(short, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 200)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 380)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 100)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 220)
        })
        fun drawnAs(w: Int, h: Int): Boolean {
            val picture = (part(short, R.id.picture) as? ImageView)?.drawable as? BitmapDrawable ?: return false
            return kotlin.math.abs(picture.bitmap.width - w * density) < 2 && kotlin.math.abs(picture.bitmap.height - h * density) < 2
        }
        until("upright, it is narrow and tall") { drawnAs(200, 220) }
        runOnMainSync {
            val sideways = app.createConfigurationContext(Configuration(app.resources.configuration).apply { orientation = Configuration.ORIENTATION_LANDSCAPE })
            val view = host.createView(sideways, short, manager.getAppWidgetInfo(short))
            stage.addView(view, FrameLayout.LayoutParams((380 * density).toInt(), (100 * density).toInt()))
            hosted[short] = view
        }
        until("sideways, it is wide and short") { drawnAs(380, 100) }
        clear()
        book.delete(north.id)
    }

    /** Edits made by hand are kept. */
    private fun edits() {
        val book = lookBook(app)
        val activity = open(DayNight.DAY)
        tap("Style")
        tap("Dot: Sunset glasses")
        check("the dot has a face", book.look(1).style.dot == Dot.SUNSET)
        shot("style-dot")
        tap("Card follows the day", kind = "Switch")
        check("the card follows the day", book.look(1).style.changes)
        tap("Wave follows the sky", kind = "Switch")
        check("so does the wave", book.look(1).style.fades)
        shot("style-day")
        tap("Back from Style"); shot("style-said"); tap("Style")
        tap("Card follows the day", kind = "Switch"); tap("Wave follows the sky", kind = "Switch")
        check("and neither does now", !book.look(1).style.changes && !book.look(1).style.fades)
        tap("Dot: Plain")
        check("the dot is plain", book.look(1).style.dot == Dot.PLAIN)
        tap("Back from Style")
        tap("Moon", kind = "Switch")
        check("Moon switched off", !book.look(1).of(Sky.MOON).on)
        tap("Moon", kind = "Switch")
        check("Moon switched on", book.look(1).of(Sky.MOON).on)
        tap("Sun")
        tap("Countdown", kind = "Switch")
        check("Countdown switched off", Face.COUNTDOWN !in book.look(1).of(Sky.SUN).showing)
        tap("Countdown", kind = "Switch")
        tap("Back from Sun")

        // Seasons waits to be turned on, then has a button of its own.
        check("Seasons starts off", !book.look(1).of(Sky.SEASONS).on)
        tap("Seasons", kind = "Switch")
        check("Seasons switched on", book.look(1).of(Sky.SEASONS).on)
        for ((fromRight, sky) in listOf(0 to "Seasons, Year of daylight.", 1 to "Moon, Times.", 2 to "Sun, Times.")) {
            pressPreview(fromRight)
            find(sky, part = true)
        }
        pressPreview(0)
        find("Seasons, Year of daylight.", part = true)
        shot("preview-year")
        tap("Seasons, Year of daylight.", part = true)
        find("Seasons, Year so far.", part = true)
        shot("preview-so-far")
        tap("Seasons, Year so far.", part = true)
        find("Seasons, Time of year.", part = true)
        shot("preview-season")
        tap("Seasons", kind = "Switch")
        close(activity)
    }

    /** One of the switch's buttons on the app's preview. */
    private fun pressPreview(fromRight: Int) {
        val card = Rect().also { find("Woodstock. ", part = true).getBoundsInScreen(it) }
        touch(
            card.right - (Renderer.RIGHT_DP + Renderer.TOGGLE_DP * (fromRight + 0.5f)) * density,
            card.top + Renderer.HEADER_DP / 2 * density,
        )
        settle()
    }

    // ---- Widgets, hosted as a launcher does

    private lateinit var stage: FrameLayout
    private val host by lazy { AppWidgetHost(app, 7) }
    private val hosted = mutableMapOf<Int, AppWidgetHostView>()
    private val density get() = app.resources.displayMetrics.density

    /** One of our widgets, for real: the system keeps it, sends its taps to
     *  the app, and hands back what the app draws. */
    private fun place(look: Int, x: Int, y: Int, w: Int, h: Int): Int {
        val id = host.allocateAppWidgetId()
        val manager = AppWidgetManager.getInstance(app)
        lookBook(app).assign(id, look)
        check("widget $id bound", manager.bindAppWidgetIdIfAllowed(id, ComponentName(app, SolarWidget::class.java)))
        runOnMainSync {
            val view = host.createView(app, id, manager.getAppWidgetInfo(id))
            view.setPadding(0, 0, 0, 0)
            stage.addView(view, FrameLayout.LayoutParams((w * density).toInt(), (h * density).toInt()).apply {
                leftMargin = (x * density).toInt()
                topMargin = (y * density).toInt()
            })
            hosted[id] = view
        }
        // What a launcher reports. The view's own way of saying it takes off
        // padding this one doesn't have.
        manager.updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
        })
        until("widget $id drew") { words(id).isNotEmpty() }
        return id
    }

    private fun clear() {
        runOnMainSync { stage.removeAllViews() }
        hosted.keys.toList().forEach { host.deleteAppWidgetId(it) }
        hosted.clear()
        settle()
    }

    private fun part(id: Int, area: Int): View? = hosted.getValue(id).findViewById(area)
    private fun words(id: Int): String = part(id, R.id.tap_wave)?.contentDescription?.toString().orEmpty()

    /** A finger on one part of a widget; then what it says has to change. */
    private fun press(id: Int, area: Int, expected: String) {
        // A part that has only just appeared isn't in its place yet.
        settle()
        until("widget $id is laid out") { part(id, area)?.let { it.width > 0 && !it.isLayoutRequested } == true }
        val view = part(id, area) ?: error("widget $id has no such part")
        val at = IntArray(2)
        runOnMainSync { view.getLocationOnScreen(at) }
        check("part of widget $id can be tapped", view.isShown && view.width > 0)
        touch(at[0] + view.width / 2f, at[1] + view.height / 2f)
        until("widget $id says $expected") { words(id).contains(expected) }
    }

    private fun widgets() {
        shell("appwidget grantbind --package ${app.packageName} --user 0")
        val book = lookBook(app)
        val activity = open(DayNight.DAY)
        runOnMainSync {
            stage = FrameLayout(activity).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF6B8FA8.toInt(), 0xFF24303F.toInt()))
                fitsSystemWindows = true
            }
            activity.setContentView(stage)
            host.startListening()
        }

        val second = book.copy(1)
        book.save(second.copy(name = "Second"))
        book.editing = 1
        val first = place(1, 16, 60, 340, 170)
        val other = place(second.id, 16, 250, 340, 170)
        shot("widget-placed")

        press(first, R.id.tap_wave, "Sun, Countdown.")
        press(first, R.id.tap_wave, "Sun, Day length.")
        press(first, R.id.tap_second, "Moon, Times.")
        check("the other widget stayed put", words(other).contains("Sun, Times."))
        press(first, R.id.tap_wave, "Moon, Countdown.")
        press(first, R.id.tap_wave, "Moon, Whole month.")
        press(other, R.id.tap_wave, "Sun, Countdown.")
        shot("widget-tapped")
        press(first, R.id.tap_wave, "Moon, Times.")
        press(first, R.id.tap_first, "Sun, Times.")

        // An edit reaches it, and what's off has no button.
        book.save(book.look(1).toggled(Sky.MOON)!!)
        SolarWidget.refreshAll(app)
        until("the switch is gone") { part(first, R.id.tap_second)?.visibility == View.GONE && part(first, R.id.tap_first)?.visibility == View.GONE }
        shot("widget-sun-only")
        book.save(book.look(1).toggled(Sky.MOON)!!)
        SolarWidget.refreshAll(app)
        until("the switch is back") { part(first, R.id.tap_second)?.visibility == View.VISIBLE }

        // The place opens the app on that widget's look.
        val place = part(other, R.id.tap_place)!!
        val at = IntArray(2)
        runOnMainSync { place.getLocationOnScreen(at) }
        touch(at[0] + place.width / 2f, at[1] + place.height / 2f)
        until("the app opened on the widget's look") { book.editing == second.id }
        clear()

        threeButtons(book.look(1))
        gallery(book.look(1))
        seasons(book.look(1))
        edges(book.look(1))
        choosing()

        book.looks().drop(1).forEach { book.delete(it.id) }
        runOnMainSync { host.stopListening() }
        host.deleteHost()
        close(activity)
    }

    /** The sun, the moon and the seasons on one widget. */
    private fun threeButtons(from: Look) {
        val book = lookBook(app)
        val id = place(1, 16, 60, 340, 170)
        check("no third button yet", part(id, R.id.tap_third)?.visibility == View.GONE)
        press(id, R.id.tap_wave, "Sun, Countdown.")
        // A widget already placed, whose look then gets the seasons.
        book.save(from.toggled(Sky.SEASONS)!!)
        SolarWidget.refreshAll(app)
        until("a third button") { part(id, R.id.tap_third)?.visibility == View.VISIBLE }
        check("it stayed where its taps had led", words(id).contains("Sun, Countdown."))
        press(id, R.id.tap_third, "Seasons, Year of daylight.")
        shot("three-year")
        press(id, R.id.tap_wave, "Seasons, Year so far.")
        shot("three-so-far")
        press(id, R.id.tap_wave, "Seasons, Time of year.")
        shot("three-season")
        press(id, R.id.tap_wave, "Seasons, Year of daylight.")
        press(id, R.id.tap_second, "Moon, Times.")
        press(id, R.id.tap_first, "Sun, Times.")
        press(id, R.id.tap_third, "Seasons, Year of daylight.")
        press(id, R.id.tap_third, "Sun, Times.")
        check("the buttons say where they go", part(id, R.id.tap_third)?.contentDescription == "Switch to Seasons")
        book.save(from)
        SolarWidget.refreshAll(app)
        until("the third button is gone") { part(id, R.id.tap_third)?.visibility == View.GONE }
        clear()
    }

    private fun page(name: String, looks: List<Look>, w: Int, h: Int, across: Int = 1) {
        looks.forEachIndexed { i, look -> place(look.id, 12 + i % across * (w + 8), 48 + i / across * (h + 8), w, h) }
        settle()
        shot("widgets-$name")
        clear()
        looks.forEach { lookBook(app).delete(it.id) }
    }

    /** The year in every theme and background, at small sizes, and in places
     *  where it is upside down, flat, or all or nothing. */
    private fun seasons(from: Look) {
        val book = lookBook(app)
        fun made(style: Style, face: Face, all: Boolean = true, at: Place = woodstock): Look {
            val new = book.copy(from.id)
            var look = new.copy(style = style, place = at).toggled(Sky.SEASONS)!!.reordered(listOf(Sky.SEASONS, Sky.SUN, Sky.MOON))
                .reordered(Sky.SEASONS, listOf(face) + (Sky.SEASONS.faces - face))
            if (!all) look = look.toggled(Sky.SUN)!!.toggled(Sky.MOON)!!
            book.save(look)
            return book.look(new.id)
        }
        val themes = Theme.entries.map { Style(theme = it) }
        for ((name, face) in listOf("year" to Face.YEAR, "so-far" to Face.PROGRESS, "season" to Face.SEASON)) {
            themes.chunked(4).forEachIndexed { i, few -> page("$name-themes-${i + 1}", few.map { made(it, face) }, 350, 160) }
            page("$name-backgrounds", Background.entries.map { made(Style(background = it, theme = Theme.entries[it.ordinal]), face) }, 350, 160)
            page("$name-small", listOf(0, 1, 5, 8).map { made(themes[it], face) }, 180, 110, across = 2)
            page("$name-smallest", listOf(0, 1, 5, 8).map { made(themes[it], face, all = false) }, 180, 100, across = 2)
            page("$name-tall", listOf(1, 9).map { made(themes[it], face) }, 350, 300)
        }
        val places = listOf(
            Place("Sydney", "", -33.87, 151.21, "Australia/Sydney"),
            Place("Quito", "", -0.18, -78.47, "America/Guayaquil"),
            Place("Singapore", "", 1.35, 103.82, "Asia/Singapore"),
            Place("Tromsø", "", 69.65, 18.96, "Europe/Oslo"),
        )
        val dotted = themes.map { it.copy(line = LineKind.DOTTED) }
        for ((name, face) in listOf("so-far" to Face.PROGRESS, "season" to Face.SEASON)) page("$name-dotted", listOf(0, 1, 6, 10).map { made(dotted[it], face) }, 350, 160)
        for ((name, face) in listOf("year" to Face.YEAR, "season" to Face.SEASON)) {
            page("$name-suns", Dot.entries.drop(1).mapIndexed { i, d -> made(themes[i * 3].copy(dot = d), face) }, 350, 160)
            page("$name-suns-small", Dot.entries.drop(1).mapIndexed { i, d -> made(themes[i * 3].copy(dot = d), face) }, 180, 100, across = 2)
        }
        page("year-places", places.map { made(Style(), Face.YEAR, at = it) }, 350, 160)
        page("year-places-striped", places.map { made(themes[1], Face.YEAR, at = it) }, 350, 160)
    }

    /** A page of widgets in different themes, backgrounds and sizes. */
    private fun gallery(from: Look) {
        fun made(style: Style, how: (Look) -> Look = { it }): Look {
            val book = lookBook(app)
            val new = book.copy(from.id)
            book.save(how(new.copy(style = style)))
            return book.look(new.id)
        }
        val moonFirst = { l: Look -> l.reordered(listOf(Sky.MOON, Sky.SUN)) }
        page("themes-1", Theme.entries.take(4).map { made(Style(theme = it)) }, 350, 160)
        page("themes-2", Theme.entries.drop(4).take(4).map { made(Style(theme = it), moonFirst) }, 350, 160)
        page("backgrounds", Background.entries.map { made(Style(background = it)) }, 350, 160)
        page("white-black", listOf(InkColor.WHITE, InkColor.BLACK, InkColor.PHONE).map { made(Style(background = Background.NONE, ink = it)) }, 350, 160)
        val themes = Theme.entries.map { Style(theme = it) }
        themes.drop(8).chunked(4).forEachIndexed { i, few -> page("themes-${i + 3}", few.map { made(it) }, 350, 160) }
        themes.chunked(4).forEachIndexed { i, few ->
            page("fade-${i + 1}", few.map { made(it.copy(fade = Fade.WAVE)) }, 350, 160)
            page("dots-${i + 1}", few.map { made(it.copy(line = LineKind.DOTTED)) }, 350, 160)
        }
        // The same, made by hand: these should match the themes' own pages.
        fun byHand(t: Theme) = Style().wearing(Theme.CUSTOM, lookBook(app).newPalette(Custom.of(t)))
        page("by-hand", listOf(Theme.SUNRISE, Theme.WHOLE_DAY, Theme.RAINBOW, Theme.LAVA_LAMP).map { made(byHand(it)) }, 350, 160)
        page("by-theme", listOf(Theme.SUNRISE, Theme.WHOLE_DAY, Theme.RAINBOW, Theme.LAVA_LAMP).map { made(Style(theme = it)) }, 350, 160)
        page("line-by-day", listOf(Theme.LAVA_LAMP, Theme.NIGHT_SHIFT, Theme.FLOWER_POWER).map { made(byHand(it).let { s -> s.following(true) }) }, 350, 160)
        page("day-and-fade", listOf(Theme.WHOLE_DAY, Theme.RAINBOW, Theme.LAVA_LAMP).map { made(byHand(it).let { s -> s.copy(fade = Fade.WAVE).following(true) }) }, 350, 160)
        val suns = Dot.entries.drop(1)
        page("suns", suns.mapIndexed { i, d -> made(themes[i * 3].copy(dot = d)) }, 350, 160)
        page("suns-clear", Background.entries.mapIndexed { i, b -> made(Style(background = b, theme = Theme.SUNSET, dot = suns[i % suns.size])) }, 350, 160)
        page("suns-small", suns.mapIndexed { i, d -> made(themes[i * 2 + 1].copy(dot = d)) }, 172, 110, across = 2)
        page("moons", suns.mapIndexed { i, d -> made(themes[i * 4 + 1].copy(dot = d), moonFirst) }, 350, 160)
        page("moons-small", suns.mapIndexed { i, d -> made(themes[i * 5].copy(dot = d), moonFirst) }, 172, 110, across = 2)
        val pale = listOf(Theme.DESERT_MOTEL, Theme.ALMANAC, Theme.FIELD_NOTES, Theme.MAIN_STAGE)
        page("pale-by-day", pale.map { made(Style(theme = it).following(true)) }, 350, 160)
        page("fade-dots-clear", Background.entries.map { made(Style(background = it, theme = Theme.SUNRISE, fade = Fade.WAVE, line = LineKind.DOTTED)) }, 350, 160)
        page("fade-moon", listOf(0, 1, 5, 9).map { made(themes[it].copy(fade = Fade.WAVE), moonFirst) }, 350, 160)
        page("rainbow-small", listOf(Theme.RAINBOW, Theme.WHOLE_DAY, Theme.SUNRISE, Theme.SUNSET).map { made(Style(theme = it)) }, 172, 110, across = 2)
        val mixed = made(Style(theme = Theme.RAINBOW, dot = Dot.SUNSET)) { it.wearing(Sky.MOON, Own(Theme.FIELD_NOTES, Dot.SUNSET)) }
        page("own", listOf(mixed, made(mixed.style) { mixed.copy(id = it.id, name = it.name).reordered(listOf(Sky.MOON, Sky.SUN)) }), 350, 160)
        page("small", listOf(0, 1, 5, 8).map { made(Style(theme = Theme.entries[it])) }, 172, 110, across = 2)
    }

    /** The screen the launcher opens when a widget is placed. */
    private fun choosing() {
        val id = host.allocateAppWidgetId()
        // As a launcher does before opening it. Android 8 fails without.
        check("widget $id bound", AppWidgetManager.getInstance(app).bindAppWidgetIdIfAllowed(id, ComponentName(app, SolarWidget::class.java)))
        val intent = Intent(app, PickLookActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivitySync(intent)
        SystemClock.sleep(2500)
        shot("choose-a-look")
        tap("Second", part = true)
        until("the look was chosen") { lookBook(app).showing(id).look.name == "Second" }
        host.deleteAppWidgetId(id)
    }

    // ---- Eyes and hands

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun settle() {
        runCatching { ui.waitForIdle(400, 6000) }
        SystemClock.sleep(500)
        // A slow emulator puts a box over the app to say its own parts are slow.
        val screen = nodes()
        if (screen.none { it.text?.contains("isn't responding") == true && it.text?.contains("Hippie") != true }) return
        screen.firstOrNull { it.text?.toString() == "Wait" }?.let { button ->
            val on = Rect().also { button.getBoundsInScreen(it) }
            touch(on.exactCenterX(), on.exactCenterY())
            SystemClock.sleep(1500)
        }
    }

    private fun check(what: String, right: Boolean) {
        check(right) { "Not so: $what" }
        checks++
        Log.i(TAG, "ok: $what")
    }

    private fun until(what: String, right: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < end) {
            var now = false
            runOnMainSync { now = right() }
            if (now) return check(what, true)
            SystemClock.sleep(150)
        }
        check(what, false)
    }

    private fun nodes(from: AccessibilityNodeInfo? = ui.rootInActiveWindow): List<AccessibilityNodeInfo> =
        if (from == null) emptyList() else listOf(from) + (0 until from.childCount).flatMap { nodes(from.getChild(it)) }

    private fun find(
        words: String, kind: String? = null, part: Boolean = false, anyCase: Boolean = false, last: Boolean = false,
    ): AccessibilityNodeInfo {
        val end = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < end) {
            val found = nodes().filter { n ->
                val said = listOfNotNull(n.text?.toString(), n.contentDescription?.toString())
                (if (kind == null) n.className?.endsWith("Switch") != true else n.className?.endsWith(kind) == true) &&
                    n.className?.endsWith("EditText") != true &&
                    said.any { if (part) it.contains(words, anyCase) else it.equals(words, anyCase) }
            }
            (if (last) found.lastOrNull() else found.firstOrNull())?.let { return it }
            SystemClock.sleep(200)
        }
        error("Nothing on screen says \"$words\"")
    }

    private fun tap(words: String, kind: String? = null, part: Boolean = false, anyCase: Boolean = false, last: Boolean = false) {
        find(words, kind, part, anyCase, last).performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
        settle()
        val on = Rect().also { find(words, kind, part, anyCase, last).getBoundsInScreen(it) }
        touch(on.exactCenterX(), on.exactCenterY())
        settle()
    }

    private fun type(words: String) {
        val box = nodes().first { it.className?.endsWith("EditText") == true }
        box.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, words) },
        )
    }

    private fun touch(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        for ((action, wait) in listOf(MotionEvent.ACTION_DOWN to 60L, MotionEvent.ACTION_UP to 0L)) {
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            check(ui.injectInputEvent(e, true)) { "The system refused a touch at $x, $y" }
            SystemClock.sleep(wait)
        }
    }

    /** The screen, and everything on it a screen reader could say. */
    private fun shot(name: String) {
        settle()
        val picture = ui.takeScreenshot() ?: error("No screenshot")
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(folder, "spoken.txt").appendText("== $name (Android ${Build.VERSION.SDK_INT})\n" + nodes().mapNotNull { n ->
            val said = listOfNotNull(n.text, n.contentDescription).joinToString(" | ").replace("\n", " ").take(300)
            if (said.isEmpty()) null else "  ${n.className?.split(".")?.last()}: $said" +
                (if (n.isCheckable) " [${if (n.isChecked) "on" else "off"}]" else "") +
                n.actionList.filter { it.label != null }.joinToString("") { " <${it.label}>" }
        }.joinToString("\n") + "\n")
    }

    private companion object {
        const val TAG = "HippieTour"
    }
}
