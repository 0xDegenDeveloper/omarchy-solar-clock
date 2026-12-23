package io.novemberfork.hippiewidgets.core

import java.io.File
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Where and when the sky is awkward: far north, the days clocks change, a
 *  phone far from home, and a phone older than a zone's name. */
class EdgesTest {
    private val dir = File(System.getProperty("engineDir"))
    private val clock = Clock(Engine { name -> File(dir, name).readText() })
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli().toDouble()

    private val newYork = Place("New York", "", 40.7, -74.0, "America/New_York")
    private val tromso = Place("Tromsø", "", 69.6496, 18.957, "Europe/Oslo")

    @Test fun tomorrowIsInTomorrowsHour() {
        val eve = ms("2027-03-14T01:00:00Z")
        val sun = clock.snapshot(newYork, Sky.SUN, Face.TIMES, eve)
        assertTrue(sun.markers.any { it.kind == "sunrise" && it.role == "next" && it.clock.startsWith("7:") }, "${sun.markers}")
        assertTrue(Regex("Solar noon tomorrow 1:0\\d PM").matches(sun.fact), sun.fact)
        val in24 = clock.snapshot(newYork, Sky.SUN, Face.TIMES, eve, hours24 = true)
        assertTrue(in24.markers.any { it.role == "next" && it.clock.startsWith("07:") }, "${in24.markers}")
        assertTrue("13:0" in in24.fact, in24.fact)
        // And the moon's: rises and sets after the change agree with their distance from now.
        for (hours24 in listOf(false, true)) for (m in clock.snapshot(newYork, Sky.MOON, Face.TIMES, eve, hours24 = hours24).markers) {
            val at = eve + (m.fraction - clock.snapshot(newYork, Sky.MOON, Face.TIMES, eve).nowFraction!!) * 33 * 3_600_000
            val hour = Instant.ofEpochMilli(at.toLong()).atZone(ZoneId.of("America/New_York")).hour
            val said = m.clock.substringBefore(":").toInt() % 12
            assertTrue(said == hour % 12 || said == (hour + 1) % 12 || said == (hour + 11) % 12, "${m.clock} at $hour")
        }
    }

    @Test fun noSunriseIsSaid() {
        for (face in listOf(Face.TIMES, Face.COUNTDOWN, Face.LENGTH)) {
            val winter = clock.snapshot(tromso, Sky.SUN, face, ms("2026-12-23T11:00:00Z"))
            assertEquals("No sunrise today", winter.steps?.big)
            assertEquals("No sunrise today", winter.example)
            assertTrue(winter.time.endsWith(" now"))
            assertEquals("Sun up all day", clock.snapshot(tromso, Sky.SUN, face, ms("2027-06-21T11:00:00Z")).steps?.big)
        }
    }

    /** The first and last days of polar night have a sunrise, and it's the
     *  one people wait for. */
    @Test fun aDayWithASunriseSaysSo() {
        fun big(iso: String) = clock.snapshot(tromso, Sky.SUN, Face.TIMES, ms(iso)).steps
        val back = big("2026-01-15T08:00:00Z")!!
        assertTrue(Regex("Sunrise 11:\\d\\d AM").matches(back.big), "$back")
        assertTrue(Regex("In 2h \\d+m").matches(back.small), "$back")
        val last = big("2026-11-27T14:00:00Z")!!
        assertTrue(Regex("Sunset 11:\\d\\d AM").matches(last.big), "$last")
        assertTrue(Regex("3h \\d+m ago").matches(last.small), "$last")
        assertEquals("No sunrise today", big("2026-12-10T11:00:00Z")?.big)
    }

    @Test fun thereIsAlwaysSomethingToSee() {
        val places = listOf(
            tromso, Place("Reykjavík", "", 64.15, -21.94, "Atlantic/Reykjavik"), Place("Fairbanks", "", 64.84, -147.7, "America/Anchorage"),
            Place("McMurdo", "", -77.85, 166.67, "Antarctica/McMurdo"),
            // Saved with the phone's zone, on a phone that has since moved.
            newYork.copy(zone = "Asia/Tokyo"), newYork.copy(zone = "Europe/London"),
        )
        for (p in places) for (day in 0 until 365 step 5) {
            val now = ms("2026-01-01T00:00:00Z") + day * 86_400_000.0 + day % 24 * 3_600_000.0
            for (sky in listOf(Sky.SUN, Sky.MOON)) {
                val s = clock.snapshot(p, sky, Face.TIMES, now)
                assertTrue(s.hasCurve || sky == Sky.SUN && s.steps != null, "${p.name} ${p.zone} $sky day $day")
            }
        }
    }

    @Test fun oldPhonesKnowNewZoneNames() {
        val since = listOf("Europe/Kyiv", "America/Nuuk", "America/Ciudad_Juarez", "America/Coyhaique", "Asia/Qostanay", "Pacific/Kanton")
        fun old(id: String) = if (id in since) throw DateTimeException("Unknown") else ZoneId.of(id)
        val now = Instant.parse("2026-12-23T00:00:00Z")
        for (id in since) assertEquals(ZoneId.of(id).rules.getOffset(now), zoneOf(id, ::old).rules.getOffset(now), id)
        assertEquals(ZoneId.systemDefault(), zoneOf(""))
        assertEquals(ZoneId.systemDefault(), zoneOf("Moon/Tranquility"))
    }
}
