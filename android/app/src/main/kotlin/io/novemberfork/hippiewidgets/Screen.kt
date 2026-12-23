package io.novemberfork.hippiewidgets

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import io.novemberfork.hippiewidgets.core.DayNight

/**
 * A screen of the app, in the day or night colors chosen in Settings. Only
 * the screen itself is told: the widgets, and pictures of them, are drawn
 * with the application's context, which goes on following the device.
 */
abstract class Screen : Activity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val night = dayNight(base).night ?: return
        applyOverrideConfiguration(Configuration().apply {
            uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dressSplash()
    }

    protected fun choose(dayNight: DayNight) {
        if (dayNight == dayNight(this)) return
        keepDayNight(this, dayNight)
        dressSplash()
        recreate()
    }

    /** The system draws the loading screen before the app runs, so it has to
     *  be told ahead of the next time. */
    private fun dressSplash() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        splashScreen.setSplashScreenTheme(when (dayNight(this).night) {
            null -> Resources.ID_NULL
            false -> R.style.Splash_Day
            true -> R.style.Splash_Night
        })
    }
}
