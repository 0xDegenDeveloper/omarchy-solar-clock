package io.novemberfork.hippiewidgets

import android.content.Context
import android.graphics.Bitmap
import io.novemberfork.hippiewidgets.core.Showing
import io.novemberfork.hippiewidgets.core.Snapshot

/** Draws a look as a widget shows it now. Runs the engine, which can take a
 *  moment, so call it off the main thread. `noPlace` says what to do when
 *  the look has no place yet. */
fun drawShowing(context: Context, showing: Showing, widthPx: Int, heightPx: Int, noPlace: String): Bitmap =
    drawShowing(context, showing, listOf(widthPx to heightPx), noPlace).first()

/** The same at several sizes, in pixels, computing the sky once. */
fun drawShowing(context: Context, showing: Showing, sizes: List<Pair<Int, Int>>, noPlace: String): List<Bitmap> {
    val res = context.resources
    val density = res.displayMetrics.density
    val place = showing.look.place
    val style = showing.look.style
    val snapshot = runCatching {
        SolarApp.withClock(context) {
            it.snapshot(place, showing.view, showing.mode, showing.alt, System.currentTimeMillis().toDouble())
        }
    }.getOrNull()
    val ink = style.resolveInk(context)
    return sizes.map { (width, height) ->
        Renderer.draw(
            snapshot ?: Snapshot.EMPTY,
            (place?.name?.takeIf { it.isNotBlank() } ?: "Set location").uppercase(),
            showing.view, width, height, density, density * res.configuration.fontScale,
            ink, style,
            message = when {
                place == null -> noPlace
                snapshot == null -> "Couldn't work out the sky. It's still up there."
                else -> null
            },
        )
    }
}
