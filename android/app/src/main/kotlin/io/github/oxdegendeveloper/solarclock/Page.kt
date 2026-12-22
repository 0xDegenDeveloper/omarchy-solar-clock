package io.github.oxdegendeveloper.solarclock

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import io.github.oxdegendeveloper.solarclock.core.Background
import io.github.oxdegendeveloper.solarclock.core.Look
import kotlin.math.roundToInt

// What the app's screens share.

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

/** Android 15 draws apps under the system bars, so the page is padded by
 *  them (and the keyboard), with dark icons to show on its light ground. */
fun Activity.keepClearOfBars(page: View) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    page.setOnApplyWindowInsetsListener { v, insets ->
        val i = insets.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
        )
        v.setPadding(i.left, i.top, i.right, i.bottom)
        WindowInsets.CONSUMED
    }
    val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
    window.insetsController?.setSystemBarsAppearance(dark, dark)
}

/** Stands in for the wallpaper behind a see-through look: its main colours,
 *  or a mid grey when the system won't say. Null for a solid one. */
fun Context.backdrop(look: Look): GradientDrawable? {
    if (look.style.background == Background.SOLID) return null
    val colors = wallpaperColors(this)
    val main = colors?.primaryColor?.toArgb() ?: Color.DKGRAY
    val second = colors?.secondaryColor?.toArgb() ?: main
    return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(main, second)).apply {
        cornerRadius = dp(16).toFloat()
    }
}
