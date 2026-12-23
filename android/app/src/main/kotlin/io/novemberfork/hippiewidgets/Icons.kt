package io.novemberfork.hippiewidgets

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import io.novemberfork.hippiewidgets.core.Choice
import io.novemberfork.hippiewidgets.core.Dot

// Both kinds of picture are made by tools/update-icon.

/** The picture for a dot; the plain one is drawn, not a picture. */
val Dot.picture: Int?
    get() = when (this) {
        Dot.PLAIN -> null
        Dot.SUNSET -> R.drawable.dot_sunset
        Dot.SUNRISE -> R.drawable.dot_sunrise
        Dot.SUNSET_VAN -> R.drawable.dot_sunset_van
        Dot.CLASSIC -> R.drawable.dot_classic
    }

/**
 * The app's icons. Each is an activity-alias in the manifest, and the one
 * switched on is the one launchers show, so the system keeps the choice.
 * The first has the name the app's screen used to have, so that shortcuts
 * made before there was a choice still work.
 */
enum class AppIcon(override val label: String, val picture: Int, private val alias: String) : Choice {
    SUNSET("Sunset", R.mipmap.ic_launcher, "MainActivity"),
    SUNSET_STRIPES("Sunset over the stripes", R.mipmap.ic_launcher_sunset_stripes, "IconSunsetStripes"),
    SUNRISE("Sunrise", R.mipmap.ic_launcher_sunrise, "IconSunrise"),
    SUNRISE_STRIPES("Sunrise over the stripes", R.mipmap.ic_launcher_sunrise_stripes, "IconSunriseStripes"),
    VAN("Van", R.mipmap.ic_launcher_sunset_van, "IconVan"),
    VAN_STRIPES("Van over the stripes", R.mipmap.ic_launcher_sunset_van_stripes, "IconVanStripes"),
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
