package io.github.oxdegendeveloper.solarclock

import android.content.Context
import android.graphics.Bitmap
import io.github.oxdegendeveloper.solarclock.core.Showing
import io.github.oxdegendeveloper.solarclock.core.Snapshot

/** Draws a look as a widget shows it now. Runs the engine, which can take a
 *  moment, so call it off the main thread. `noPlace` says what to do when
 *  the look has no place yet. */
fun drawShowing(context: Context, showing: Showing, widthPx: Int, heightPx: Int, noPlace: String): Bitmap {
    val res = context.resources
    val density = res.displayMetrics.density
    val place = showing.look.place
    val style = showing.look.style
    val snapshot = runCatching {
        SolarApp.withClock(context) {
            it.snapshot(place, showing.view, showing.mode, showing.alt, System.currentTimeMillis().toDouble())
        }
    }.getOrNull()
    return Renderer.draw(
        snapshot ?: Snapshot.EMPTY,
        (place?.name?.takeIf { it.isNotBlank() } ?: "Set location").uppercase(),
        showing.view, widthPx, heightPx, density, density * res.configuration.fontScale,
        style.resolveInk(context), style,
        message = when {
            place == null -> noPlace
            snapshot == null -> "Couldn't compute the sky"
            else -> null
        },
    )
}
