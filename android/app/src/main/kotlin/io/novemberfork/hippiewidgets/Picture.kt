package io.novemberfork.hippiewidgets

import android.content.Context
import android.graphics.Bitmap
import android.text.format.DateFormat
import android.util.Log
import io.novemberfork.hippiewidgets.core.Background
import io.novemberfork.hippiewidgets.core.Showing
import io.novemberfork.hippiewidgets.core.Snapshot
import io.novemberfork.hippiewidgets.core.at
import io.novemberfork.hippiewidgets.core.spoken

/** A look drawn at each size asked for, and the same in words, for screen
 *  readers. */
class Drawn(val pictures: List<Bitmap>, val words: String)

/** Draws a look as a widget shows it now. Runs the engine, which can take a
 *  moment, so call it off the main thread. `noPlace` says what to do when
 *  the look has no place yet. */
fun drawShowing(context: Context, showing: Showing, widthPx: Int, heightPx: Int, noPlace: String): Drawn =
    drawShowing(context, showing, listOf(widthPx to heightPx), noPlace)

/** The same at several sizes, in pixels, computing the sky once. */
fun drawShowing(context: Context, showing: Showing, sizes: List<Pair<Int, Int>>, noPlace: String): Drawn {
    val res = context.resources
    val density = res.displayMetrics.density
    val place = showing.look.place
    val style = showing.look.style
    val snapshot = runCatching {
        SolarApp.withClock(context) {
            it.snapshot(place, showing.sky, showing.face, System.currentTimeMillis().toDouble(), hours24 = DateFormat.is24HourFormat(context),
                tones = style.fades || style.changes)
        }
    }.onFailure { Log.e("HippieWidgets", "No sky", it) }.getOrNull()
    val colors = style.colors
    val tone = snapshot?.tone
    val ink = style.resolveInk(context, if (style.changes && tone != null) colors?.at(tone, card = style.background != Background.NONE) else colors)
    val message = when {
        place == null -> noPlace
        snapshot == null -> "Couldn't work out the sky. It's still up there."
        else -> null
    }
    val pictures = sizes.map { (width, height) ->
        Renderer.draw(
            snapshot ?: Snapshot.EMPTY,
            (place?.name?.takeIf { it.isNotBlank() } ?: "Set location").uppercase(),
            width, height, density, density * res.configuration.fontScale,
            ink, showing,
            message = message,
            face = style.dot.picture(showing.sky)?.let { context.getDrawable(it) },
        )
    }
    return Drawn(pictures, showing.spoken(snapshot ?: Snapshot.EMPTY, message))
}
