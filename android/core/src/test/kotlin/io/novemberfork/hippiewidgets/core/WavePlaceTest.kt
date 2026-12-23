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

    /** Seven rows under a narrow crest: as many dots in each, in columns. */
    @Test fun dotsKeepTheirColumns() {
        val xs = (0..120).map { it * 2f }
        val ys = xs.map { 50f - 40f * kotlin.math.cos(it / 240f * 4 * Math.PI).toFloat() }
        for (size in listOf(2f, 3.4f, 5f)) {
            val rows = dots(xs, ys, 7, size)
            assertEquals(7, rows.size)
            assertEquals(1, rows.map { it.size }.toSet().size)
            for (row in rows) {
                assertTrue(row.zipWithNext().all { (a, b) -> b.first > a.first })
                assertEquals(rows[0].map { it.first }, row.map { it.first })
            }
            // Both ends are whole, inside the edges, and no rows touch.
            assertTrue(rows[0].first().first in size * 0.2f..size && 240f - rows[0].last().first in size * 0.2f..size, "$size")
            for ((a, b) in rows.zipWithNext()) for (i in a.indices) assertTrue(b[i].second - a[i].second >= size * 0.99f)
        }
    }

    /** A label under the face on the wave goes to the nearest free side. */
    @Test fun labelsMakeRoomForTheFace() {
        val face = Box(88f, 38f, 24f, 24f)
        val far = Box(10f, 40f, 40f, 12f)
        assertEquals(far, far.clearOf(face, emptyList(), 200f, 100f))
        assertEquals(Box(48f, 45f, 40f, 12f), Box(55f, 45f, 40f, 12f).clearOf(face, emptyList(), 200f, 100f))
        assertEquals(Box(112f, 45f, 40f, 12f), Box(105f, 45f, 40f, 12f).clearOf(face, emptyList(), 200f, 100f))
        // Not onto another label, nor off the card.
        val moved = Box(55f, 45f, 40f, 12f).clearOf(face, listOf(Box(20f, 45f, 32f, 12f)), 200f, 100f)
        assertEquals(Box(55f, 62f, 40f, 12f), moved)
        val edge = Box(0f, 45f, 40f, 12f).clearOf(Box(20f, 38f, 24f, 24f), emptyList(), 60f, 100f)
        assertTrue(edge.x >= 0f && edge.x + edge.w <= 60f && !edge.hits(Box(20f, 38f, 24f, 24f)))
        // Nowhere to go: better where it was.
        val stuck = Box(5f, 5f, 40f, 12f)
        assertEquals(stuck, stuck.clearOf(Box(10f, 0f, 24f, 24f), emptyList(), 50f, 24f))
    }

    /** With no room for every time, tomorrow's goes, then any on the wave. */
    @Test fun crowdedLabels() {
        val xs = (0..100).map { it * 1.5f }
        val ys = xs.map { if (it > 60f) 40f else 10f }
        fun kept(vararg tags: Tag) = roomy(tags.toList(), xs, ys, 6f, 0f)
        val past = Tag(Box(70f, 36f, 40f, 12f), extra = false, next = false)
        val next = Tag(Box(75f, 14f, 40f, 12f), extra = false, next = true)
        val fits = Tag(Box(90f, 1f, 40f, 12f), extra = true, next = false)
        val tooHigh = fits.copy(box = Box(90f, -8f, 40f, 12f))
        assertEquals(listOf(true, true, true), kept(past, next, fits))
        assertEquals(listOf(false, true, false), kept(past, next, tooHigh))
        // What's next always stays.
        assertEquals(listOf(true), kept(tooHigh.copy(next = true)))
    }
}
