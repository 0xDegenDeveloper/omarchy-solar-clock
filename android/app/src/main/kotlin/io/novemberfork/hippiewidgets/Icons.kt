package io.novemberfork.hippiewidgets

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import io.novemberfork.hippiewidgets.core.Choice
import io.novemberfork.hippiewidgets.core.Dot
import io.novemberfork.hippiewidgets.core.Sky

// Both kinds of picture are made by tools/update-icon.

/** The face for a dot on this wave; none for the plain one, which is drawn. */
fun Dot.picture(sky: Sky): Int? = when (this) {
    Dot.PLAIN -> null
    Dot.SUNSET -> when (sky) { Sky.SUN -> R.drawable.dot_sunset_bare; Sky.MOON -> R.drawable.dot_moon_sunset; Sky.SEASONS -> R.drawable.dot_daisy_sunset }
    Dot.SUNRISE -> when (sky) { Sky.SUN -> R.drawable.dot_sunrise_bare; Sky.MOON -> R.drawable.dot_moon_sunrise; Sky.SEASONS -> R.drawable.dot_daisy_sunrise }
    Dot.SUNSET_VAN -> when (sky) { Sky.SUN -> R.drawable.dot_sunset_van_bare; Sky.MOON -> R.drawable.dot_moon_sunset_van; Sky.SEASONS -> R.drawable.dot_daisy_sunset_van }
}

/**
 * The app's icons. Each is an activity-alias in the manifest, and the one
 * switched on is the one launchers show, so the system keeps the choice.
 * The first has the name the app's screen used to have, so that shortcuts
 * made before there was a choice still work. None can ever be taken away:
 * the app would vanish for whoever had picked it.
 */
enum class AppIcon(override val label: String, val picture: Int, private val alias: String) : Choice {
    SUNSET("Sunset", R.mipmap.ic_launcher, "MainActivity"),
    SUNSET_STRIPES("Sunset over the stripes", R.mipmap.ic_launcher_sunset_bare_stripes, "IconSunsetStripes"),
    SUNRISE("Sunrise", R.mipmap.ic_launcher_sunrise_bare, "IconSunrise"),
    SUNRISE_STRIPES("Sunrise over the stripes", R.mipmap.ic_launcher_sunrise_bare_stripes, "IconSunriseStripes"),
    VAN("Van", R.mipmap.ic_launcher_sunset_van_bare, "IconVan"),
    VAN_STRIPES("Van over the stripes", R.mipmap.ic_launcher_sunset_van_bare_stripes, "IconVanStripes"),
    MOON("Moon", R.mipmap.ic_launcher_moon_sunset, "IconMoon"),
    MOON_STRIPES("Moon over the stripes", R.mipmap.ic_launcher_moon_sunset_stripes, "IconMoonStripes"),
    DAISY("Daisy", R.mipmap.ic_launcher_daisy_sunset, "IconDaisy"),
    DAISY_STRIPES("Daisy over the stripes", R.mipmap.ic_launcher_daisy_sunset_stripes, "IconDaisyStripes"),
    HEADBAND("Headband", R.mipmap.ic_launcher_sunset, "IconHeadband"),
    CLASSIC("Classic", R.mipmap.ic_launcher_classic, "IconClassic");

    fun component(context: Context) = ComponentName(context.packageName, "io.novemberfork.hippiewidgets.$alias")

    companion object {
        fun now(context: Context): AppIcon = entries.firstOrNull {
            context.packageManager.getComponentEnabledSetting(it.component(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } ?: SUNSET

        /** The new one goes on before the others go off, so there's always one. */
        fun use(context: Context, icon: AppIcon) {
            if (icon == now(context)) return
            for (it in entries.sortedBy { it != icon }) context.packageManager.setComponentEnabledSetting(
                it.component(context),
                if (it == icon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
