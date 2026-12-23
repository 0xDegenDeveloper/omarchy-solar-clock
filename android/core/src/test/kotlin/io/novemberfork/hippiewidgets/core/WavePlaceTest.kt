package io.novemberfork.hippiewidgets.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WavePlaceTest {
    private fun WavePlace.y(h: Double) = horizon - h.toFloat() * scale

    @Test fun anEvenWaveKeepsTheHorizonInTheMiddle() {
        assertEquals(WavePlace(50f, 44f), placeWave(listOf(-1.0, 0.0, 1.0), 100f, 6f, 20f))
    }

    /** Late December's full moon: 80 degrees up, 26 below. */
    @Test fun aLopsidedWaveFillsTheHeight() {
        val p = placeWave(listOf(-0.325, 1.0), 100f, 6f, 20f)
        assertEquals(6f, p.y(1.0), 0.01f)
        assertEquals(94f, p.y(-0.325), 0.01f)
        val flipped = placeWave(listOf(-1.0, 0.325), 100f, 6f, 20f)
        assertEquals(100f - p.horizon, flipped.horizon, 0.01f)
    }

    /** Far north, the moon can stay up all day, or barely rise. */
    @Test fun theHorizonLeavesRoomForLabels() {
        for (heights in listOf(listOf(0.2, 1.0), listOf(-1.0, -0.2), listOf(-0.02, 1.0), listOf(-1.0, 0.02))) {
            val p = placeWave(heights, 100f, 6f, 20f)
            assertTrue(p.horizon in 20f..80f, "$heights: $p")
            for (h in heights) assertTrue(p.y(h) in 5.99f..94.01f, "$heights: $p")
        }
    }

    @Test fun aFlatOrTinyChartStaysInTheMiddle() {
        assertEquals(50f, placeWave(listOf(0.0, 0.0), 100f, 6f, 20f).horizon)
        assertEquals(15f, placeWave(listOf(-0.3, 1.0), 30f, 6f, 20f).horizon)
    }

    /** Seven layers under a narrow crest. */
    @Test fun rowsOfDotsDontCross() {
        val xs = (0..120).map { it * 2f }
        val ys = xs.map { 50f - 40f * kotlin.math.cos(it / 240f * 4 * Math.PI).toFloat() }
        assertEquals(xs.zip(ys), below(xs, ys, 0f))
        for (away in listOf(3f, 9f, 18f)) {
            val row = below(xs, ys, away)
            assertTrue(row.size > 60, "$away: ${row.size}")
            assertTrue(row.zipWithNext().all { (a, b) -> b.first > a.first }, "$away")
        }
    }
}
