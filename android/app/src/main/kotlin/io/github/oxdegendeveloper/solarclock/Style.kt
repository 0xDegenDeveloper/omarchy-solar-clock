package io.github.oxdegendeveloper.solarclock

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build

/** One look setting's choice: what the app calls it. Stored by enum name. */
interface Choice { val label: String }

/** How much of the card shows behind the wave. */
enum class Background(override val label: String, val opacity: Float) : Choice {
    SOLID("Solid", 1f), SMOKED("Smoked", 0.5f), GLASS("Glass", 0.25f), NONE("None", 0f)
}

enum class TextFont(override val label: String, val family: String) : Choice {
    SANS("Sans", "sans-serif"), LIGHT("Light", "sans-serif-light"),
    CONDENSED("Narrow", "sans-serif-condensed"), MONO("Mono", "monospace")
}

enum class TextScale(override val label: String, val sp: Float) : Choice {
    TINY("10", 10f), SMALL("11", 11f), MEDIUM("12", 12f), LARGE("13", 13f)
}

enum class InkColor(override val label: String) : Choice {
    AUTO("Auto"), WHITE("White"), BLACK("Black")
}

enum class Shading(override val label: String) : Choice {
    FILLED("Shaded"), LINE("Line only")
}

/** The line under the wave: the time now and the next noon, and so on. */
enum class BottomLine(override val label: String) : Choice {
    SHOWN("Shown"), HIDDEN("Hidden")
}

/** The look, as chosen in the app; every widget and the preview share it. */
data class Style(
    val background: Background = Background.SOLID,
    val font: TextFont = TextFont.SANS,
    val size: TextScale = TextScale.SMALL,
    val ink: InkColor = InkColor.AUTO,
    val shading: Shading = Shading.FILLED,
    val bottomLine: BottomLine = BottomLine.SHOWN,
) {
    /** Auto follows dark mode on a solid card, which brings its own paper,
     *  and the wallpaper on anything the wallpaper shows through. */
    fun resolveInk(context: Context): Renderer.Ink {
        val light = when (ink) {
            InkColor.WHITE -> true
            InkColor.BLACK -> false
            InkColor.AUTO ->
                if (background == Background.SOLID) isNight(context)
                else !wallpaperIsBright(wallpaperColors(context))
        }
        return if (light) Renderer.DARK else Renderer.LIGHT
    }

    companion object {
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
    }
}
