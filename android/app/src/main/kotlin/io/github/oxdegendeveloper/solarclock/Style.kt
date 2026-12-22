package io.github.oxdegendeveloper.solarclock

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import io.github.oxdegendeveloper.solarclock.core.Background
import io.github.oxdegendeveloper.solarclock.core.InkColor
import io.github.oxdegendeveloper.solarclock.core.Style

/** Auto follows dark mode on a solid card, which brings its own paper, and
 *  the wallpaper on anything the wallpaper shows through. */
fun Style.resolveInk(context: Context): Renderer.Ink {
    val light = when (ink) {
        InkColor.WHITE -> true
        InkColor.BLACK -> false
        InkColor.AUTO ->
            if (background == Background.SOLID) isNight(context)
            else !wallpaperIsBright(wallpaperColors(context))
    }
    return if (light) Renderer.DARK else Renderer.LIGHT
}

private fun isNight(context: Context) =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

/** The home screen wallpaper's main colours; reading them needs no
 *  permission. Null before Android 8.1 and for some live wallpapers. */
fun wallpaperColors(context: Context): WallpaperColors? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
    return runCatching {
        WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
    }.getOrNull()
}

private fun wallpaperIsBright(colors: WallpaperColors?): Boolean {
    if (colors == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
    }
    return Color.luminance(colors.primaryColor.toArgb()) > 0.5f
}
