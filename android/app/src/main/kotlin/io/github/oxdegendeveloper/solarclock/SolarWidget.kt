package io.github.oxdegendeveloper.solarclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * The home-screen widget. A launcher shows a picture the app hands it, so the
 * card is drawn into a bitmap (Renderer) with transparent tap areas over it:
 * the wave steps through the views, ☀ ☾ switch body, the place opens the app.
 * Each widget draws the look it was given and keeps its own taps (LookBook).
 * Everything is computed on the device; it refreshes every 15 minutes, on
 * each tap, and when the clock or time zone changes.
 */
class SolarWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        scheduleTicks(context)
        renderAsync(context, ids)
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
    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) =
        lookBook(context).restore(oldIds, newIds)

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_WIDGET, AppWidgetManager.INVALID_APPWIDGET_ID)
        val known = id != AppWidgetManager.INVALID_APPWIDGET_ID
        when (intent.action) {
            ACTION_WAVE -> if (known) {
                lookBook(context).tapWave(id)
                renderAsync(context, intArrayOf(id))
            }
            ACTION_VIEW -> if (known) {
                lookBook(context).tapView(id, intent.getStringExtra(EXTRA_VIEW) ?: "sun")
                renderAsync(context, intArrayOf(id))
            }
            ACTION_TICK -> renderAsync(context, if (known) intArrayOf(id) else allIds(context))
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
        thread(name = "solar-clock-widget") {
            try {
                val manager = AppWidgetManager.getInstance(app)
                for (id in ids) manager.updateAppWidget(id, views(app, manager, id))
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_WAVE = "io.github.oxdegendeveloper.solarclock.WAVE"
        const val ACTION_VIEW = "io.github.oxdegendeveloper.solarclock.VIEW"
        const val ACTION_TICK = "io.github.oxdegendeveloper.solarclock.TICK"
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
            val density = context.resources.displayMetrics.density
            val (wDp, hDp) = sizeDp(context.resources.configuration, manager.getAppWidgetOptions(id))
            val bitmap = drawShowing(
                context, lookBook(context).showing(id),
                (wDp * density).roundToInt(), (hDp * density).roundToInt(),
                noPlace = "Tap the place to choose one",
            )
            return RemoteViews(context.packageName, R.layout.widget).apply {
                setImageViewBitmap(R.id.picture, bitmap)
                setOnClickPendingIntent(R.id.tap_wave, tap(context, id, ACTION_WAVE, null))
                setOnClickPendingIntent(R.id.tap_sun, tap(context, id, ACTION_VIEW, "sun"))
                setOnClickPendingIntent(R.id.tap_moon, tap(context, id, ACTION_VIEW, "moon"))
                setOnClickPendingIntent(R.id.tap_place, openApp(context, id))
            }
        }

        /** The widget's size: launchers report a range; portrait uses the
         *  narrow width and tall height, landscape the reverse. */
        private fun sizeDp(config: Configuration, options: Bundle): Pair<Int, Int> {
            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val portrait = config.orientation != Configuration.ORIENTATION_LANDSCAPE
            val w = (if (portrait) minW else maxW).takeIf { it > 0 } ?: 300
            val h = (if (portrait) maxH else minH).takeIf { it > 0 } ?: 150
            return w to h
        }

        /** Android counts intents that differ only in their extras as one, so
         *  each widget's taps get an address of their own. Without it, every
         *  tap would go to the widget drawn last. */
        private fun address(id: Int, what: String): Uri = Uri.parse("solarclock://widget/$id/$what")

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
