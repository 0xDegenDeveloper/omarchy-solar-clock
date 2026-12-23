package io.novemberfork.hippiewidgets

import android.annotation.TargetApi
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import io.novemberfork.hippiewidgets.core.Background
import io.novemberfork.hippiewidgets.core.InkColor
import io.novemberfork.hippiewidgets.core.Style
import io.novemberfork.hippiewidgets.core.Theme
import io.novemberfork.hippiewidgets.core.ThemeColors

/** A theme brings its own colours. Otherwise, Auto follows dark mode on a solid card, which brings its own paper, and
 *  the wallpaper on anything the wallpaper shows through. Phone does the
 *  same in the phone's own colours, which came with Android 12; before that
 *  it is the same as Auto. `colors` are the theme's now, if they change. */
fun Style.resolveInk(context: Context, colors: ThemeColors? = this.colors): Renderer.Ink {
    colors?.let { return themeInk(context, it) }
    val light = when (ink) {
        InkColor.WHITE -> true
        InkColor.BLACK -> false
        InkColor.AUTO, InkColor.PHONE ->
            if (background == Background.SOLID) isNight(context)
            else !wallpaperIsBright(wallpaperColors(context))
    }
    if (ink == InkColor.PHONE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return phoneInk(context, light)
    return if (light) Renderer.DARK else Renderer.LIGHT
}

/** A theme's text on its solid card is its own. When the wallpaper shows, the
 *  colour setting counts too, since only the owner knows the lock screen's. */
private fun Style.themeInk(context: Context, colors: ThemeColors): Renderer.Ink {
    if (background == Background.SOLID) return Renderer.Ink(colors.ink, colors.paper, colors)
    val darkWallpaper = !wallpaperIsBright(wallpaperColors(context))
    // Text of someone's own choosing is left alone.
    val own = if (theme == Theme.CUSTOM) colors.ink else colors.textOn(background, darkWallpaper)
    val text = when {
        ink == InkColor.WHITE -> Renderer.DARK
        ink == InkColor.BLACK -> Renderer.LIGHT
        ink == InkColor.PHONE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            phoneInk(context, colors.darkBehind(background, darkWallpaper))
        else -> Renderer.Ink(own, if (own == colors.ink) colors.paper else colors.ink)
    }
    return Renderer.Ink(text.ink, colors.paper, colors, halo = text.paper)
}

/** The phone's own accent, light on dark or dark on light. The shades are far
 *  apart, so the quieter text stays readable whatever the wallpaper. */
@TargetApi(Build.VERSION_CODES.S)
private fun phoneInk(context: Context, light: Boolean) =
    if (light) Renderer.Ink(context.getColor(android.R.color.system_accent1_100), context.getColor(android.R.color.system_accent1_900))
    else Renderer.Ink(context.getColor(android.R.color.system_accent1_800), context.getColor(android.R.color.system_accent1_50))

fun isNight(context: Context) =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

/** The home screen wallpaper's main colours; reading them needs no
 *  permission. Null before Android 8.1 and for some live wallpapers. */
fun wallpaperColors(context: Context): WallpaperColors? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
    return runCatching {
        WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
    }.getOrNull()
}

/** The one there's most of, if Android says. */
fun wallpaperColor(context: Context): Int? =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) null else wallpaperColors(context)?.primaryColor?.toArgb()

private fun wallpaperIsBright(colors: WallpaperColors?): Boolean {
    if (colors == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
    }
    return Color.luminance(colors.primaryColor.toArgb()) > 0.5f
}
