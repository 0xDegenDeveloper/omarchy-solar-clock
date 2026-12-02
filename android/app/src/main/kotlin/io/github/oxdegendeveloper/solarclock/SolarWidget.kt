package io.github.oxdegendeveloper.solarclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * The home-screen widget. A launcher shows a picture the app hands it, so the
 * card is drawn into a bitmap (Renderer) with transparent tap areas over it:
 * the wave steps through the views, ☀ ☾ switch body, the place opens the app.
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

    override fun onReceive(context: Context, intent: Intent) {
        val store = Store(context)
        when (intent.action) {
            ACTION_WAVE -> { store.state = store.state + 1; renderAsync(context, allIds(context)) }
            ACTION_VIEW -> { store.pickView(intent.getStringExtra(EXTRA_VIEW) ?: "sun"); renderAsync(context, allIds(context)) }
            ACTION_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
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

        /** Redraws every widget, e.g. after the place changes in the app. */
        fun refreshAll(context: Context) {
            context.sendBroadcast(Intent(context, SolarWidget::class.java).setAction(ACTION_TICK))
        }

        private fun allIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, SolarWidget::class.java))

        private fun views(context: Context, manager: AppWidgetManager, id: Int): RemoteViews {
            val store = Store(context)
            val res = context.resources
            val density = res.displayMetrics.density
            val (wDp, hDp) = sizeDp(res.configuration, manager.getAppWidgetOptions(id))
            val place = store.place
            val view = store.view
            val snapshot = runCatching {
                SolarApp.withClock(context) { it.snapshot(place, view, store.mode, store.alt, System.currentTimeMillis().toDouble()) }
            }.getOrNull()
            val night = (res.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val bitmap = Renderer.draw(
                snapshot ?: io.github.oxdegendeveloper.solarclock.core.Snapshot.EMPTY,
                (place?.name?.takeIf { it.isNotBlank() } ?: "Set location").uppercase(),
                view,
                (wDp * density).roundToInt(),
                (hDp * density).roundToInt(),
                density,
                density * res.configuration.fontScale,
                if (night) Renderer.DARK else Renderer.LIGHT,
                message = when {
                    place == null -> "Tap the place to choose one"
                    snapshot == null -> "Couldn't compute the sky"
                    else -> null
                },
            )
            return RemoteViews(context.packageName, R.layout.widget).apply {
                setImageViewBitmap(R.id.picture, bitmap)
                setOnClickPendingIntent(R.id.tap_wave, broadcast(context, ACTION_WAVE, null, 1))
                setOnClickPendingIntent(R.id.tap_sun, broadcast(context, ACTION_VIEW, "sun", 2))
                setOnClickPendingIntent(R.id.tap_moon, broadcast(context, ACTION_VIEW, "moon", 3))
                setOnClickPendingIntent(
                    R.id.tap_place,
                    PendingIntent.getActivity(
                        context, 4, Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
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

        private fun broadcast(context: Context, action: String, view: String?, code: Int): PendingIntent {
            val intent = Intent(context, SolarWidget::class.java).setAction(action)
            if (view != null) intent.putExtra(EXTRA_VIEW, view)
            return PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun tickIntent(context: Context): PendingIntent = broadcast(context, ACTION_TICK, null, 5)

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
