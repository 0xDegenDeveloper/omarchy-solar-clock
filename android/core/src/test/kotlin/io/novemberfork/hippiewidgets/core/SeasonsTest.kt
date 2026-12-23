package io.novemberfork.hippiewidgets.core

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What engine/test/seasons.js checks in Node, as Rhino gives it to a widget. */
class SeasonsTest {
    private val dir = File(System.getProperty("engineDir"))
    private val clock = Clock(Engine { name -> File(dir, name).readText() })
    private val woodstock = Place("Woodstock", "", 42.0409, -74.1182, "America/New_York")

    private fun ms(iso: String) = java.time.Instant.parse(iso).toEpochMilli().toDouble()
    private fun year(lat: Double, lon: Double, zone: String, iso: String) =
        clock.snapshot(Place("", "", lat, lon, zone), Sky.SEASONS, Face.YEAR, ms(iso))

    @Test fun aYearOfDaylight() {
        val s = clock.snapshot(woodstock, Sky.SEASONS, Face.YEAR, ms("2026-12-23T17:00:00Z"))
        assertEquals(listOf("Jun 21, 15h 15m", "Dec 21, 9h 7m"), s.markers.map { it.text })
        assertEquals(listOf<String?>("peak", "trough"), s.markers.map { it.place })
        assertEquals("9h 7m today", s.time)
        assertTrue(s.fact.endsWith("longer than yesterday"), s.fact)
        assertEquals(121, s.heights.size)
        assertTrue(abs(s.nowFraction!! - 356.5 / 365) < 1e-9)
        assertTrue(s.outside && s.hasCurve)
        assertNull(s.steps)
        // With both behind it, the example is the longest.
        assertEquals("Longest day Jun 21, 15h 15m", s.example)
    }

    @Test fun placesAndDaysKeepTheirOwnYear() {
        val now = "2026-12-23T17:00:00Z"
        val first = year(42.0, -74.0, "America/New_York", now)
        assertEquals("Shortest day Jun 21", year(-33.87, 151.21, "Australia/Sydney", "2026-03-01T01:00:00Z").example.substringBefore(","))
        assertEquals(first, year(42.0, -74.0, "America/New_York", now))
        assertTrue(first.time != year(42.0, -74.0, "America/New_York", "2026-11-23T17:00:00Z").time)
    }

    @Test fun wherever() {
        assertEquals("0h today", year(69.65, 18.96, "Europe/Oslo", "2026-12-10T11:00:00Z").time)
        assertEquals("24h today", year(69.65, 18.96, "Europe/Oslo", "2026-06-10T11:00:00Z").time)
        val flat = year(0.0, -78.5, "America/Guayaquil", "2026-05-05T17:00:00Z")
        assertEquals("About 12h 8m all year", flat.example)
        for (lat in listOf(-90.0, -66.5, -5.0, 0.0, 5.0, 66.5, 90.0)) {
            val s = year(lat, 179.9, "Pacific/Auckland", "2028-02-29T11:30:00Z")
            assertTrue(s.heights.all { it in -1.0..1.0 } && s.markers.isNotEmpty() && s.nowFraction!! in 0.0..1.0, "$lat")
        }
    }

    @Test fun theYearSoFar() {
        val s = clock.snapshot(woodstock, Sky.SEASONS, Face.PROGRESS, ms("2026-12-23T12:00:00Z"))
        assertEquals("7:00 AM now" to "9 days left", s.time to s.fact)
        val steps = assertNotNull(s.steps)
        assertEquals(Triple(12, "97% done", "2026, that is"), Triple(steps.count, steps.big, steps.small))
        assertTrue(!s.hasCurve)
        assertEquals("19:00 now", clock.snapshot(woodstock, Sky.SEASONS, Face.PROGRESS, ms("2026-12-24T00:00:00Z"), hours24 = true).time)
        // Already next year in Tokyo.
        val tokyo = clock.snapshot(woodstock.copy(zone = "Asia/Tokyo"), Sky.SEASONS, Face.PROGRESS, ms("2027-12-31T20:00:00Z"))
        assertEquals("2028, that is" to "366 days left", tokyo.steps!!.small to tokyo.fact)
    }

    /** The month it's on has to show up on the card. */
    @Test fun accentsAreNotTheCard() {
        fun light(c: Int) = 3 * (c shr 16 and 255) + 6 * (c shr 8 and 255) + (c and 255)
        for (t in Theme.entries) t.colors?.let { assertTrue(abs(light(it.accent) - light(it.paper)) > 300, t.label) }
        assertEquals(0xFFEF7B26.toInt(), Theme.SUNSET_VAN.colors!!.accent)
        assertEquals(0xFFD8DB7A.toInt(), Theme.AVOCADO_FRIDGE.colors!!.accent)
    }

    /** Near the equator the year is flat, and should look it. */
    @Test fun aSmallWaveStaysSmall() {
        val heights = listOf(0.01, 0.02, 0.01)
        val full = placeWave(heights, 100f, 10f, 20f)
        val small = placeWave(heights, 100f, 10f, 20f, least = 0.2)
        assertTrue(full.scale * 0.02f > 60f)
        assertTrue(small.scale * 0.02f < 5f)
        assertEquals(50f, small.horizon, 0.01f)
        val big = listOf(-0.3, 0.4)
        assertEquals(placeWave(big, 100f, 10f, 20f), placeWave(big, 100f, 10f, 20f, least = 0.2))
    }

    /** Printed, not checked: how long the first drawing of a year takes. */
    @Test fun howLong() {
        val start = System.nanoTime()
        Clock(Engine { name -> File(dir, name).readText() }).snapshot(woodstock, Sky.SEASONS, Face.YEAR, ms("2026-12-23T17:00:00Z"))
        println("year: ${(System.nanoTime() - start) / 1_000_000} ms, engine included")
    }
}
