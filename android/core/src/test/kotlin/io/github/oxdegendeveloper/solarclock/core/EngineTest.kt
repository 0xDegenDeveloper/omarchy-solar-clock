package io.github.oxdegendeveloper.solarclock.core

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Rhino must give exactly what Node (engine/test/sun.js) and the Mac app's
 * JavaScriptCore give. The expected strings below were printed by Node from
 * the same engine files, for Virginia Beach at 7:08 PM on Nov 30 2026 (UTC-5).
 */
class EngineTest {
    private val dir = File(System.getProperty("engineDir"))
    private val engine = Engine { name -> File(dir, name).readText() }
    private val clock = Clock(engine)

    private val lat = 36.85293
    private val lon = -75.97799
    private val off = -18000.0
    private val now = 1796083680000.0  // 2026-12-01T00:08:00Z
    private val home = Place("Virginia Beach", "", lat, lon, "America/New_York")

    @Test fun constantsLoad() {
        assertTrue(engine.scrubReach > 1)
        assertTrue(abs(engine.synodicMs / 86_400_000 - 29.53) < 0.01)
        assertTrue(clock.searchCities("tok").first().name == "Tokyo")
    }

    @Test fun placesKeepTheirOwnMoon() {
        val tokyo = Place("Tokyo", "", 35.6895, 139.69171, "Asia/Tokyo")
        val shared = Clock(engine)
        val a = shared.snapshot(home, "moon", 0, false, now)
        val b = shared.snapshot(tokyo, "moon", 0, false, now)
        assertEquals(a, shared.snapshot(home, "moon", 0, false, now))
        assertEquals(b, shared.snapshot(tokyo, "moon", 0, false, now))
        assertEquals(b, Clock(engine).snapshot(tokyo, "moon", 0, false, now))
        assertEquals(2, shared.moonEventRuns)
    }

    @Test fun sunMatchesNode() {
        val report = engine.call("localReport", lat, lon, now, off)
        val curve = engine.call("daylightCurve", report, now, 0.0)
        val markers = curve.field("markers").items().map { listOf(it.str("kind"), it.str("clock"), it.str("when"), it.str("role")) }
        assertEquals(
            listOf(
                listOf("sunrise", "6:57 AM", "12h 11m ago", "context"),
                listOf("sunset", "4:48 PM", "2h 20m ago", "prev"),
                listOf("sunrise", "6:58 AM", "in 11h 50m", "next"),
            ),
            markers,
        )
        assertTrue(abs(curve.num("nowFraction")!! - 0.5053003533568905) < 1e-12)
        assertTrue(abs(engine.number("solarHeight", curve, 0.25)!! - 0.9100525003621497) < 1e-12)
        assertEquals("Sunrise @ 6:58 AM, 11h 50m", engine.string("tooltip", engine.call("upcomingSunEvent", report, now), now))
    }

    @Test fun moonMatchesNode() {
        val events = engine.call("moonEvents", lat, lon, now - 86_400_000, now + 86_400_000).items()
            .map { listOf(it.str("kind"), engine.string("clockFromMs", it.num("at"), off)) }
        assertEquals(
            listOf(
                listOf("moonrise", "10:31 PM"), listOf("moonset", "12:09 PM"),
                listOf("moonrise", "11:39 PM"), listOf("moonset", "12:36 PM"),
            ),
            events,
        )
    }

    @Test fun eachViewsLine() {
        assertEquals("7:08 PM now · Solar noon tomorrow 11:53 AM", clock.snapshot(home, "sun", 0, false, now).line)
        assertEquals("7:08 PM now · Solar noon in 16h 45m", clock.snapshot(home, "sun", 0, true, now).line)
        assertEquals("Day 1m 7s shorter than yesterday", clock.snapshot(home, "sun", 1, false, now).line)
        assertEquals("7:08 PM now · Lunar noon tomorrow 6:13 AM", clock.snapshot(home, "moon", 0, false, now).line)
        assertEquals("53% · 8 days until new moon", clock.snapshot(home, "moon", 1, false, now).line)
        assertEquals("Sunrise @ 6:58 AM, 11h 50m", clock.tooltip(home, now))
    }

    @Test fun eachViewsPicture() {
        val sun = clock.snapshot(home, "sun", 0, false, now)
        assertEquals(Clock.STEPS + 1, sun.heights.size)
        assertEquals(LabelMode.CLOCK, sun.labelMode)
        assertNotNull(sun.nowFraction)
        assertEquals(listOf("6:57 AM", "4:48 PM", "6:58 AM"), sun.markers.map { it.clock })

        val lengths = clock.snapshot(home, "sun", 1, false, now)
        assertEquals(LabelMode.SECTIONS, lengths.labelMode)
        assertEquals(listOf(true to "9h 51m", false to "14h 10m"), lengths.sections.map { it.day to it.text })

        val moon = clock.snapshot(home, "moon", 0, true, now)
        assertEquals(LabelMode.WHEN, moon.labelMode)
        assertTrue(moon.markers.isNotEmpty() && moon.markers.all { it.kind.startsWith("moon") })
        assertTrue(moon.heights.all { it in -1.0..1.0 })

        val cycle = clock.snapshot(home, "moon", 1, false, now)
        assertEquals(listOf("Nov 24" to "peak", "Dec 8" to "trough"), cycle.markers.map { it.text to it.place })
    }

    @Test fun noPlaceDrawsNothing() {
        assertEquals(Snapshot.EMPTY, clock.snapshot(null, "sun", 0, false, now))
    }
}
