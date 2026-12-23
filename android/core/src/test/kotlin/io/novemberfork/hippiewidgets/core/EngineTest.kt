package io.novemberfork.hippiewidgets.core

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
    }

    @Test fun placesKeepTheirOwnMoon() {
        val tokyo = Place("Tokyo", "", 35.6895, 139.69171, "Asia/Tokyo")
        val shared = Clock(engine)
        val a = shared.snapshot(home, Sky.MOON, Face.TIMES, now)
        val b = shared.snapshot(tokyo, Sky.MOON, Face.TIMES, now)
        assertEquals(a, shared.snapshot(home, Sky.MOON, Face.TIMES, now))
        assertEquals(b, shared.snapshot(tokyo, Sky.MOON, Face.TIMES, now))
        assertEquals(b, Clock(engine).snapshot(tokyo, Sky.MOON, Face.TIMES, now))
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
        fun lines(sky: Sky, face: Face) = clock.snapshot(home, sky, face, now).let { it.time to it.fact }
        assertEquals("7:08 PM now" to "Solar noon tomorrow 11:53 AM", lines(Sky.SUN, Face.TIMES))
        assertEquals("7:08 PM now" to "Solar noon in 16h 45m", lines(Sky.SUN, Face.COUNTDOWN))
        assertEquals("7:08 PM now" to "Day 1m 7s shorter than yesterday", lines(Sky.SUN, Face.LENGTH))
        assertEquals("7:08 PM now" to "Lunar noon tomorrow 6:13 AM", lines(Sky.MOON, Face.TIMES))
        assertEquals("7:08 PM now" to "53% · 8 days until new moon", lines(Sky.MOON, Face.MONTH))
        assertEquals("Sunrise @ 6:58 AM, 11h 50m", clock.tooltip(home, now))
    }

    @Test fun eachViewsExample() {
        assertEquals("Sunrise 6:58 AM", clock.snapshot(home, Sky.SUN, Face.TIMES, now).example)
        assertEquals("Sunrise in 11h 50m", clock.snapshot(home, Sky.SUN, Face.COUNTDOWN, now).example)
        assertEquals("Daylight 9h 51m", clock.snapshot(home, Sky.SUN, Face.LENGTH, now).example)
        assertEquals("Moonrise 11:39 PM", clock.snapshot(home, Sky.MOON, Face.TIMES, now).example)
        assertEquals("New moon Dec 8", clock.snapshot(home, Sky.MOON, Face.MONTH, now).example)
        assertEquals("", Snapshot.EMPTY.example)
    }

    @Test fun eachViewsPicture() {
        val sun = clock.snapshot(home, Sky.SUN, Face.TIMES, now)
        assertEquals(Clock.STEPS + 1, sun.heights.size)
        assertEquals(LabelMode.CLOCK, sun.labelMode)
        assertNotNull(sun.nowFraction)
        assertEquals(listOf("6:57 AM", "4:48 PM", "6:58 AM"), sun.markers.map { it.clock })

        val lengths = clock.snapshot(home, Sky.SUN, Face.LENGTH, now)
        assertEquals(LabelMode.SECTIONS, lengths.labelMode)
        assertEquals(listOf(true to "9h 51m", false to "14h 10m"), lengths.sections.map { it.day to it.text })

        val moon = clock.snapshot(home, Sky.MOON, Face.COUNTDOWN, now)
        assertEquals(LabelMode.WHEN, moon.labelMode)
        assertTrue(moon.markers.isNotEmpty() && moon.markers.all { it.kind.startsWith("moon") })
        assertTrue(moon.heights.all { it in -1.0..1.0 })

        val cycle = clock.snapshot(home, Sky.MOON, Face.MONTH, now)
        assertEquals(listOf("Nov 24" to "peak", "Dec 8" to "trough"), cycle.markers.map { it.text to it.place })
    }

    @Test fun twentyFourHourTimes() {
        fun at(sky: Sky, face: Face, ms: Double = now) = clock.snapshot(home, sky, face, ms, hours24 = true)
        val sun = at(Sky.SUN, Face.TIMES)
        assertEquals(listOf("06:57", "16:48", "06:58"), sun.markers.map { it.clock })
        assertEquals("19:08 now" to "Solar noon tomorrow 11:53", sun.time to sun.fact)
        assertEquals("Sunrise 06:58", sun.example)
        val moon = at(Sky.MOON, Face.TIMES)
        assertEquals("Lunar noon tomorrow 06:13", moon.fact)
        assertEquals("Moonrise 23:39", moon.example)
        assertEquals("Solar noon in 16h 45m", at(Sky.SUN, Face.COUNTDOWN).fact)
        // Midnight and noon, which 12-hour clocks write oddly.
        assertEquals("00:00 now", at(Sky.SUN, Face.TIMES, 1796101200000.0).time)
        assertEquals("12:00 now", at(Sky.SUN, Face.TIMES, 1796144400000.0).time)
        // The next caller gets what it asks for, from the same engine.
        assertEquals("7:08 PM now", clock.snapshot(home, Sky.SUN, Face.TIMES, now).time)
        assertEquals("6:58 AM", clock.snapshot(home, Sky.SUN, Face.TIMES, now).markers.last().clock)
    }

    @Test fun noPlaceDrawsNothing() {
        assertEquals(Snapshot.EMPTY, clock.snapshot(null, Sky.SUN, Face.TIMES, now))
    }
}
