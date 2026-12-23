package io.novemberfork.hippiewidgets.core

import kotlin.math.max
import kotlin.math.min

/** Where the horizon goes, down from the top, and how far a height of 1 is
 *  from it. */
data class WavePlace(val horizon: Float, val scale: Float)

/**
 * Fits a wave to the chart's height by moving the horizon, keeping its shape:
 * the moon can climb three times as far above the horizon as it dips below,
 * or the reverse two weeks later. `pad` is kept clear at the top and bottom,
 * and `room` either side of the horizon, for the labels. A wave that doesn't
 * reach `least` from the horizon is drawn as small as it is.
 */
fun placeWave(heights: List<Double>, height: Float, pad: Float, room: Float, least: Double = 0.0): WavePlace {
    val up = max(least, heights.maxOrNull() ?: 0.0).toFloat()
    val down = max(least, -(heights.minOrNull() ?: 0.0)).toFloat()
    val mid = height / 2
    if (up + down <= 0f) return WavePlace(mid, max(1f, mid - pad))
    val wanted = pad + up * (height - 2 * pad) / (up + down)
    val horizon = if (room >= mid) mid else wanted.coerceIn(room, height - room)
    val scale = min(
        if (up > 0f) (horizon - pad) / up else Float.MAX_VALUE,
        if (down > 0f) (height - pad - horizon) / down else Float.MAX_VALUE,
    )
    return WavePlace(horizon, max(1f, scale))
}

/** The wave moved `away` below itself, square to it, as x and y. Inside a bend
 *  tighter than that the ends would cross, so what comes too near is left out. */
fun below(xs: List<Float>, ys: List<Float>, away: Float): List<Pair<Float, Float>> {
    if (away <= 0f) return xs.zip(ys)
    val n = xs.size - 1
    val least = away * away * 0.96f
    return xs.indices.map { i ->
        val dx = xs[minOf(n, i + 1)] - xs[maxOf(0, i - 1)]
        val dy = ys[minOf(n, i + 1)] - ys[maxOf(0, i - 1)]
        val by = away / maxOf(0.01f, kotlin.math.hypot(dx, dy))
        xs[i] - dy * by to ys[i] + dx * by
    }.filter { (x, y) -> xs.indices.all { k -> (xs[k] - x) * (xs[k] - x) + (ys[k] - y) * (ys[k] - y) >= least } }
}
