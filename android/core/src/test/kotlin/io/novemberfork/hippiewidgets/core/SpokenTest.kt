package io.novemberfork.hippiewidgets.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class SpokenTest {
    private val dir = File(System.getProperty("engineDir"))
    private val clock = Clock(Engine { name -> File(dir, name).readText() })
    private val now = 1796083680000.0  // 2026-12-01T00:08:00Z
    private val home = Place("Virginia Beach", "", 36.85293, -75.97799, "America/New_York")
    private val look = Look(1, "Home", home, startingSkies(), Style())

    private fun say(showing: Showing) =
        showing.spoken(clock.snapshot(showing.look.place, showing.sky, showing.face, now))

    @Test fun saysWhatTheWidgetShows() {
        val sun = look.opening()
        assertEquals("Virginia Beach. Sun, Times. Sunrise 6:58 AM. 7:08 PM now. Solar noon tomorrow 11:53 AM.", say(sun))
        assertEquals(
            "Virginia Beach. Sun, Countdown. Sunrise in 11 hours 50 minutes. 7:08 PM now. Solar noon in 16 hours 45 minutes.",
            say(sun.waveTapped()),
        )
        assertEquals(
            "Virginia Beach. Sun, Day length. Daylight 9 hours 51 minutes. 7:08 PM now. Day 1 minute 7 seconds shorter than yesterday.",
            say(sun.waveTapped().waveTapped()),
        )
        assertEquals(
            "Virginia Beach. Moon, Whole month. New moon Dec 8. 7:08 PM now. 53% lit, 8 days until new moon.",
            say(sun.copy(sky = Sky.MOON, face = Face.MONTH)),
        )
    }

    @Test fun leavesOutWhatIsOff() {
        assertEquals("Virginia Beach. Sun, Times. Sunrise 6:58 AM.", say(look.lines(Sky.SUN, time = false, fact = false).opening()))
        assertEquals("Virginia Beach. Sun, Times. Sunrise 6:58 AM. 7:08 PM now.", say(look.lines(Sky.SUN, time = true, fact = false).opening()))
    }

    @Test fun aMessageStandsInForTheSky() {
        val nowhere = look.copy(place = null).opening()
        assertEquals("No place yet. Tap the place to choose one.", nowhere.spoken(Snapshot.EMPTY, "Tap the place to choose one"))
        assertEquals("Virginia Beach. Couldn't work it out.", look.opening().spoken(Snapshot.EMPTY, "Couldn't work it out."))
        // Coordinates can come without a name.
        assertEquals("Oh well.", look.copy(place = home.copy(name = "")).opening().spoken(Snapshot.EMPTY, "Oh well."))
    }

    @Test fun saysWhatTappingDoes() {
        val sun = look.opening()
        assertEquals("Next view, Countdown.", sun.waveHint)
        val one = look.toggled(Sky.SUN, Face.COUNTDOWN)!!.toggled(Sky.SUN, Face.LENGTH)!!.opening()
        assertEquals("This is the only view.", one.waveHint)
        // Tapping the one showing goes to the next.
        assertEquals("Switch to Moon", sun.skyHint(Sky.MOON))
        assertEquals("Sun is showing. Switch to Moon", sun.skyHint(Sky.SUN))
    }

    @Test fun saysTheSeasons() {
        val year = look.toggled(Sky.SEASONS)!!.open(Sky.SEASONS)
        assertEquals(
            "Virginia Beach. Seasons, Year of daylight. Shortest day Dec 21, 9 hours 38 minutes. 9 hours 51 minutes today. 1 minute 10 seconds shorter than yesterday.",
            say(year),
        )
        assertEquals("Virginia Beach. Seasons, Year so far. 91% done. 7:08 PM now. 32 days left.", say(year.waveTapped()))
        assertEquals("Next view, Year so far.", year.waveHint)
        assertEquals("Seasons is showing. Switch to Sun", year.skyHint(Sky.SEASONS))
    }
}
