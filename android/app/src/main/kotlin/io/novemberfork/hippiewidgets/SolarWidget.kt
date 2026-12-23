package io.novemberfork.hippiewidgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import io.novemberfork.hippiewidgets.core.Showing
import io.novemberfork.hippiewidgets.core.Sky
import io.novemberfork.hippiewidgets.core.WidgetSize
import io.novemberfork.hippiewidgets.core.guessSizes
import io.novemberfork.hippiewidgets.core.skyHint
import io.novemberfork.hippiewidgets.core.waveHint
import java.io.File
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * The home-screen widget. A launcher shows a picture the app hands it, so the
 * card is drawn into a bitmap (Renderer) with transparent tap areas over it:
 * the wave steps through the views, ☀ ☾ switch between them, the place opens the app.
 * Each widget draws the look it was given and keeps its own taps (LookBook).
 * Everything is computed on the device; it refreshes every 15 minutes, on
 * each tap, and when the clock, its 12 or 24 hours, or the time zone changes.
 */
class SolarWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        scheduleTicks(context)
        renderAsync(context, ids)
        Shop.followUp(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        renderAsync(context, intArrayOf(id))
    }

    override fun onEnabled(context: Context) = scheduleTicks(context)

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(tickIntent(context))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val book = lookBook(context)
        ids.forEach { book.forget(it) }
    }

    /** The system then calls onUpdate with the new ids, which draws them. */
    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) {
        lookBook(context).restore(oldIds, newIds)
        // Their looks came with them, so the launcher needn't ask again.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val manager: AppWidgetManager = AppWidgetManager.getInstance(context) ?: return
        for (id in newIds) manager.updateAppWidgetOptions(
            id, Bundle().apply { putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true) },
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_WIDGET, AppWidgetManager.INVALID_APPWIDGET_ID)
        val known = id != AppWidgetManager.INVALID_APPWIDGET_ID
        when (intent.action) {
            // Any app can send these, so only for a widget there is.
            ACTION_WAVE -> if (known && id in allIds(context)) {
                lookBook(context).tapWave(id)
                renderAsync(context, intArrayOf(id))
            }
            ACTION_VIEW -> if (known && id in allIds(context)) {
                Sky.of(intent.getStringExtra(EXTRA_VIEW))?.let { lookBook(context).tapSky(id, it) }
                renderAsync(context, intArrayOf(id))
            }
            ACTION_TICK -> renderAsync(context, if (known) intArrayOf(id) else allIds(context))
            // The first also comes when the phone switches between 12 and 24 hours.
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                renderAsync(context, allIds(context))
            else -> super.onReceive(context, intent)
        }
    }

    /** Rendering runs the engine, which can take a moment (the moon's rises
     *  and sets most of all), so it runs off the main thread. */
    private fun renderAsync(context: Context, ids: IntArray) {
        if (ids.isEmpty()) return
        val pending = goAsync()
        val app = context.applicationContext
        thread(name = "hippie-widgets-widget") {
            try {
                val manager = AppWidgetManager.getInstance(app)
                runCatching { SolarApp.fillZones(app) }
                // One at a time, so the last to draw is the last to have read
                // the widget's look and size.
                for (id in ids) synchronized(drawing) { manager.updateAppWidget(id, views(app, manager, id)) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val drawing = Any()

        const val ACTION_WAVE = "io.novemberfork.hippiewidgets.WAVE"
        const val ACTION_VIEW = "io.novemberfork.hippiewidgets.VIEW"
        const val ACTION_TICK = "io.novemberfork.hippiewidgets.TICK"
        const val EXTRA_VIEW = "view"
        const val EXTRA_WIDGET = "widget"

        /** Redraws one widget. */
        fun refresh(context: Context, id: Int) {
            context.sendBroadcast(
                Intent(context, SolarWidget::class.java).setAction(ACTION_TICK).putExtra(EXTRA_WIDGET, id),
            )
        }

        /** Redraws every widget, e.g. after a look changes in the app. */
        fun refreshAll(context: Context) {
            context.sendBroadcast(Intent(context, SolarWidget::class.java).setAction(ACTION_TICK))
        }

        /** None on a device without widgets, which has no manager either. */
        fun allIds(context: Context): IntArray {
            val manager: AppWidgetManager? = AppWidgetManager.getInstance(context)
            return manager?.getAppWidgetIds(ComponentName(context, SolarWidget::class.java)) ?: IntArray(0)
        }

        private fun views(context: Context, manager: AppWidgetManager, id: Int): RemoteViews {
            val showing = lookBook(context).showing(id)
            val metrics = context.resources.displayMetrics
            fun px(dp: Int) = (dp * metrics.density).roundToInt()
            fun draw(sizes: List<WidgetSize>) = drawShowing(
                context, showing, sizes.map { px(it.width) to px(it.height) }, noPlace = "Tap the place to choose one",
            ).let { drawn -> drawn.pictures.map { card(context, id, it, showing, drawn.words) } }

            // One for each way the phone can be held: it turns without asking
            // for another.
            val upright = size(manager.getAppWidgetOptions(id), portrait = true)
            val sideways = size(manager.getAppWidgetOptions(id), portrait = false)
            if (upright != null && sideways != null) {
                val both = listOf(upright, sideways).distinct()
                // Android refuses pictures bigger than one and a half screens.
                val portrait = metrics.widthPixels <= metrics.heightPixels
                val room = metrics.widthPixels / metrics.density * metrics.heightPixels / metrics.density * 1.4f
                val fit = both.sumOf { it.width * it.height } < room
                val drawn = draw(if (fit) both else listOf(if (portrait) upright else sideways))
                return if (drawn.size == 1) drawn.first() else RemoteViews(drawn[1], drawn[0])
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return draw(listOf(WidgetSize(300, 150))).first()

            // The launcher hasn't said how big the widget is. Stretching one
            // picture to fit would blur it, so offer several. Android picks
            // one by the widget's real size, and it's shown as drawn.
            val screen = WidgetSize((metrics.widthPixels / metrics.density).toInt(), (metrics.heightPixels / metrics.density).toInt())
            val portrait = screen.width <= screen.height
            val others = allIds(context).toList().mapNotNull { size(manager.getAppWidgetOptions(it), portrait) }
            val sizes = guessSizes(screen, others)
            return RemoteViews(
                sizes.zip(draw(sizes)).associate { (size, views) ->
                    views.setViewLayoutWidth(R.id.card, size.width.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
                    views.setViewLayoutHeight(R.id.card, size.height.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
                    SizeF(size.width.toFloat(), size.height.toFloat()) to views
                },
            )
        }

        /** The picture, with its tap areas over it. The wave's area covers
         *  most of the picture, so that is where a screen reader finds what
         *  the picture says. */
        private fun card(context: Context, id: Int, picture: Bitmap, showing: Showing, words: String) =
            RemoteViews(context.packageName, R.layout.widget).apply {
                setImageViewBitmap(R.id.picture, picture)
                setOnClickPendingIntent(R.id.tap_wave, tap(context, id, ACTION_WAVE, null))
                setContentDescription(R.id.tap_wave, "$words ${showing.waveHint}")
                // Said each time, since a launcher can reuse the last views.
                listOf(R.id.tap_first, R.id.tap_second, R.id.tap_third).forEachIndexed { i, area ->
                    val sky = showing.buttons.getOrNull(i)
                    setViewVisibility(area, if (sky == null) View.GONE else View.VISIBLE)
                    if (sky != null) {
                        setOnClickPendingIntent(area, tap(context, id, ACTION_VIEW, sky.name))
                        setContentDescription(area, showing.skyHint(sky))
                    }
                }
                setOnClickPendingIntent(R.id.tap_place, openApp(context, id))
                val place = showing.look.place?.name.orEmpty().ifBlank { "No place yet" }
                setContentDescription(R.id.tap_place, "$place. Opens the app.")
            }

        /**
         * Shows the first look in the launcher's list of widgets, in place of
         * the picture everyone gets. Android 15 brought this, and allows it
         * about twice an hour, so it's only done when something has changed.
         */
        fun updatePickerPreview(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
            val app = context.applicationContext
            thread(name = "hippie-widgets-picker") {
                // Android's to refuse, and nothing depends on it.
                runCatching {
                    val manager: AppWidgetManager = AppWidgetManager.getInstance(app) ?: return@thread
                    val opening = lookBook(app).looks().first().opening()
                    if (opening.look.place == null) return@thread
                    // It isn't redrawn while it's there, so no time of day.
                    val look = opening.look.lines(opening.sky, time = false, fact = opening.look.of(opening.sky).fact)
                    // Not backed up: another phone won't have the picture.
                    val shown = File(app.noBackupFilesDir, "picker-preview")
                    val version = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
                    val now = "$version ${LocalDate.now()} ${DateFormat.is24HourFormat(app)} ${isNight(app)} $look"
                    if (shown.exists() && shown.readText() == now) return@thread
                    val density = app.resources.displayMetrics.density
                    val drawn = drawShowing(app, look.open(opening.sky), (320 * density).roundToInt(), (160 * density).roundToInt(), noPlace = "")
                    val views = RemoteViews(app.packageName, R.layout.widget)
                    views.setImageViewBitmap(R.id.picture, drawn.pictures.first())
                    val taken = manager.setWidgetPreview(
                        ComponentName(app, SolarWidget::class.java), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, views,
                    )
                    if (taken) shown.writeText(now)
                }
            }
        }

        /** The widget's size: launchers report a range; portrait uses the
         *  narrow width and tall height, landscape the reverse. Null until
         *  the launcher has reported it. */
        private fun size(options: Bundle, portrait: Boolean): WidgetSize? {
            val w = options.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
            val h = options.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            return if (w > 0 && h > 0) WidgetSize(w, h) else null
        }

        /** Android counts intents that differ only in their extras as one, so
         *  each widget's taps get an address of their own. Without it, every
         *  tap would go to the widget drawn last. */
        private fun address(id: Int, what: String): Uri = Uri.parse("hippiewidgets://widget/$id/$what")

        private fun tap(context: Context, id: Int, action: String, view: String?): PendingIntent {
            val intent = Intent(context, SolarWidget::class.java).setAction(action)
                .setData(address(id, view ?: "wave"))
                .putExtra(EXTRA_WIDGET, id)
            if (view != null) intent.putExtra(EXTRA_VIEW, view)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        /** Opens the app on this widget's look, whether or not it's running. */
        private fun openApp(context: Context, id: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setData(address(id, "place"))
                .putExtra(EXTRA_WIDGET, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun tickIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 5, Intent(context, SolarWidget::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** Every 15 minutes, inexact so the system can batch it with other
         *  wake-ups; the clock itself needs no network. */
        fun scheduleTicks(context: Context) {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            alarms.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
                AlarmManager.INTERVAL_FIFTEEN_MINUTES,
                tickIntent(context),
            )
        }
    }
}
