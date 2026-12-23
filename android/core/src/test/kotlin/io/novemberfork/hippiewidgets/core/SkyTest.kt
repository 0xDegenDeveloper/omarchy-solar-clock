package io.novemberfork.hippiewidgets.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SkyTest {
    private val look = Look(1, "Home", null, startingSkies(), Style())

    @Test fun opensOnWhateverIsFirst() {
        assertEquals(Sky.SUN to Face.TIMES, look.opening().let { it.sky to it.face })
        val moonFirst = look.reordered(listOf(Sky.MOON, Sky.SUN))
        assertEquals(Sky.MOON, moonFirst.opening().sky)
        val lengthFirst = look.reordered(Sky.SUN, listOf(Face.LENGTH, Face.TIMES, Face.COUNTDOWN))
        assertEquals(Face.LENGTH, lengthFirst.opening().face)
        // The first one that is on, that is.
        assertEquals(Face.TIMES, lengthFirst.toggled(Sky.SUN, Face.LENGTH)!!.opening().face)
        assertEquals(Sky.SUN, moonFirst.toggled(Sky.MOON)!!.opening().sky)
    }

    @Test fun oneAlwaysStaysOn() {
        val sunOnly = look.toggled(Sky.MOON)!!
        assertNull(sunOnly.toggled(Sky.SUN))
        assertEquals(look, sunOnly.toggled(Sky.MOON))
        val one = look.toggled(Sky.SUN, Face.TIMES)!!.toggled(Sky.SUN, Face.LENGTH)!!
        assertNull(one.toggled(Sky.SUN, Face.COUNTDOWN))
    }

    @Test fun tappingTheWaveGoesThroughWhatIsOn() {
        val two = look.toggled(Sky.SUN, Face.COUNTDOWN)!!.opening()
        assertEquals(Face.LENGTH, two.waveTapped().face)
        assertEquals(Face.TIMES, two.waveTapped().waveTapped().face)
    }

    @Test fun buttonsFollowWhatIsOn() {
        assertEquals(listOf(Sky.SUN, Sky.MOON), look.opening().buttons)
        assertEquals(listOf(Sky.MOON, Sky.SUN), look.reordered(listOf(Sky.MOON, Sky.SUN)).opening().buttons)
        assertEquals(emptyList(), look.toggled(Sky.MOON)!!.opening().buttons)
        val onMoon = look.opening().waveTapped().skyTapped(Sky.MOON)
        assertEquals(Sky.MOON to Face.TIMES, onMoon.sky to onMoon.face)
        // Tapping the one showing goes to the next.
        assertEquals(Sky.SUN, onMoon.skyTapped(Sky.MOON).sky)
    }

    @Test fun keptAsText() {
        val edited = look.reordered(listOf(Sky.MOON, Sky.SUN)).toggled(Sky.SUN)!!
            .reordered(Sky.MOON, listOf(Face.MONTH, Face.TIMES, Face.COUNTDOWN)).toggled(Sky.MOON, Face.TIMES)!!
            .lines(Sky.MOON, time = false, fact = true)
        assertEquals(edited.skies, skiesFrom(edited.skies.asText()))
        assertEquals("MOON+ MONTH+ TIMES- COUNTDOWN+ time- fact+;SUN- TIMES+ COUNTDOWN+ LENGTH+ time+ fact+;SEASONS- YEAR+ PROGRESS+ SEASON+ time+ fact+", edited.skies.asText())
    }

    /** From a newer or older version, or damaged. */
    @Test fun whatIsMissingIsAddedOff() {
        val old = skiesFrom("SUN+ TIDES+ LENGTH+ time+ fact-;PLANETS+ TIMES+")!!
        assertEquals("SUN+ LENGTH+ TIMES- COUNTDOWN- time+ fact-;MOON- TIMES+ COUNTDOWN+ MONTH+ time+ fact+;SEASONS- YEAR+ PROGRESS+ SEASON+ time+ fact+", old.asText())
        for (bad in listOf("", ";;", "nonsense", "SUN- TIMES-", "SUN+ SUN+;SUN- TIMES-")) {
            val skies = skiesFrom(bad) ?: startingSkies()
            assertEquals(Sky.entries.toSet(), skies.map { it.sky }.toSet(), bad)
            assertEquals(Sky.entries.size, skies.size, bad)
            assert(skies.any { it.on } && skies.all { it.showing.isNotEmpty() }) { bad }
        }
    }

    @Test fun seasonsWaitToBeTurnedOn() {
        assertEquals(listOf(Sky.SUN, Sky.MOON), look.opening().buttons)
        assertEquals(startingSkies(), olderSkies("sun", 0, line = true))
        // Kept by a version without them, moon first and the sun off.
        assertEquals(false, skiesFrom("MOON+ TIMES+ COUNTDOWN+ MONTH+ time+ fact+;SUN- TIMES+")!!.first { it.sky == Sky.SEASONS }.on)
        for (state in 0..2) assertEquals(false, olderSkies("seasons", state, line = true).first { it.sky == Sky.SEASONS }.on)
    }

    @Test fun threeButtonsGoRound() {
        val three = look.toggled(Sky.SEASONS)!!
        assertEquals(listOf(Sky.SUN, Sky.MOON, Sky.SEASONS), three.opening().buttons)
        val seasons = three.opening().skyTapped(Sky.SEASONS)
        assertEquals(Sky.SEASONS to Face.YEAR, seasons.sky to seasons.face)
        assertEquals(Face.PROGRESS, seasons.waveTapped().face)
        assertEquals(Face.SEASON, seasons.waveTapped().waveTapped().face)
        assertEquals(Face.YEAR, seasons.waveTapped().waveTapped().waveTapped().face)
        assertEquals(Sky.SUN, seasons.skyTapped(Sky.SEASONS).sky)
        assertEquals(Sky.MOON, seasons.skyTapped(Sky.MOON).sky)
        val first = three.reordered(listOf(Sky.SEASONS, Sky.MOON, Sky.SUN)).reordered(Sky.SEASONS, listOf(Face.PROGRESS, Face.YEAR))
        assertEquals(Sky.SEASONS to Face.PROGRESS, first.opening().let { it.sky to it.face })
        assertEquals(first.skies, skiesFrom(first.skies.asText()))
    }
}
