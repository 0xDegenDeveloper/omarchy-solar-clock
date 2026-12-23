package io.novemberfork.hippiewidgets.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Colors that follow the sun and the year. */
class FadeTest {
    private val dir = File(System.getProperty("engineDir"))
    private val clock = Clock(Engine { name -> File(dir, name).readText() })
    private val woodstock = Place("Woodstock", "", 42.0409, -74.1182, "America/New_York")
    private val noon = ms("2026-12-23T16:56:00Z")

    private fun ms(iso: String) = java.time.Instant.parse(iso).toEpochMilli().toDouble()
    private fun shown(sky: Sky, face: Face, at: Double = noon, place: Place = woodstock) = clock.snapshot(place, sky, face, at, tones = true)

    @Test fun onlyWhenAskedFor() {
        val plain = clock.snapshot(woodstock, Sky.SUN, Face.TIMES, noon)
        assertEquals(emptyList(), plain.tones)
        assertNull(plain.tone)
    }

    @Test fun theWaveKnowsItsSky() {
        for (sky in listOf(Sky.SUN, Sky.MOON)) {
            val s = shown(sky, Face.TIMES)
            assertEquals(FADE_STEPS + 1, s.tones.size)
            // Its own colours while it's up, whichever it is.
            for (i in 0..FADE_STEPS) s.heights[i * 2].let { h -> if (kotlin.math.abs(h) > 0.05) assertEquals(if (h > 0) "day" else "night", s.tones[i].to, "$sky $i $h") }
            assertTrue(s.tones.any { it.to == "day" && it.amount == 1.0 })
            assertTrue(s.tones.any { it.to == "night" && it.amount == 1.0 })
        }
        assertEquals("day", shown(Sky.SUN, Face.TIMES).tone!!.to)
        assertEquals("night", shown(Sky.SUN, Face.TIMES, ms("2026-12-23T06:00:00Z")).tone!!.to)
        // A month has no time of day, and a year has its seasons.
        assertEquals(emptyList(), shown(Sky.MOON, Face.MONTH).tones)
        assertNotNull(shown(Sky.MOON, Face.MONTH).tone)
        assertEquals("winter", shown(Sky.SEASONS, Face.YEAR).tones.first().from)
        assertEquals("summer", shown(Sky.SEASONS, Face.YEAR, place = woodstock.copy(latitude = -34.0)).tones.first().from)
    }

    /** Day has a colour, even where the line is only the text's. */
    @Test fun daysAreGold() {
        val day = Tone("rise", "day", 1.0)
        val night = Tone("rise", "night", 1.0)
        fun warm(c: Int) = (c shr 16 and 255) - (c and 255)
        for (t in Theme.entries.filter { it.colors != null && it.colors!!.stripes.isEmpty() }) {
            val c = t.colors!!
            assertTrue(warm(c.layersAt(day, c.paper).first()) > 50, t.label)
            if (c.line != c.ink) assertEquals(c.line, c.layersAt(day, c.paper).first(), t.label)
            assertTrue(warm(c.layersAt(night, c.paper).first()) < 0, t.label)
        }
    }

    @Test fun layersFade() {
        val own = Theme.SUNSET_VAN.colors!!
        fun at(tone: Tone) = own.layersAt(tone, own.paper)
        assertEquals(own.stripes, at(Tone("rise", "day", 1.0)))
        // However many layers there are, they run from one end of the palette to the other.
        for (t in Theme.entries) t.colors?.let { c ->
            val count = max(1, c.stripes.size)
            for (from in listOf("rise", "set")) for (to in listOf("day", "night")) for (i in 0..10) assertEquals(count, c.layersAt(Tone(from, to, i / 10.0), c.paper).size)
        }
        assertEquals(Theme.SUNRISE.colors!!.stripes, Theme.SUNRISE.colors!!.layersAt(Tone("rise", "night", 0.0), 0xFF000000.toInt()))
        assertEquals(Theme.SUNSET.colors!!.stripes, Theme.SUNSET.colors!!.layersAt(Tone("set", "night", 0.0), 0xFF000000.toInt()))
    }

    /** The night's colors are pale, and some cards are too. */
    @Test fun theWaveShowsOnEveryCard() {
        val tones = listOf("rise", "set", "winter", "spring", "summer", "fall").flatMap { a ->
            (if (a == "rise" || a == "set") listOf("day", "night") else listOf("winter", "spring", "summer", "fall")).flatMap { b -> (0..10).map { Tone(a, b, it / 10.0) } }
        }
        val cards = Theme.entries.mapNotNull { t -> t.colors?.let { t.label to it } } +
            listOf("white" to ThemeColors(0xFFFFFF, 0x111111), "black" to ThemeColors(0x111111, 0xEEEEEE))
        for ((name, c) in cards) for (tone in tones) {
            val first = c.layersAt(tone, c.paper).first()
            assertTrue(contrast(first, c.paper) >= 2.95, "$name $tone ${contrast(first, c.paper)}")
        }
    }

    /** The one theme whose card changes too, readable all the way through. */
    @Test fun aWholeDay() {
        assertEquals(listOf(Theme.WHOLE_DAY), Theme.entries.filter { it.changes })
        val c = Theme.WHOLE_DAY.colors!!
        for (from in listOf("rise", "set")) for (to in listOf("day", "night")) for (i in 0..20) {
            val now = c.at(Tone(from, to, i / 20.0))
            val quiet = mix(now.paper, now.ink, QUIET)
            assertTrue(contrast(quiet, now.paper) >= 4.5, "$from $to $i ${contrast(quiet, now.paper)}")
            assertTrue(contrast(now.stripes.first(), now.paper) >= 3.0, "$from $to $i")
            assertEquals(c.stripes.size, now.stripes.size)
        }
        assertEquals(c.paper, c.at(Tone("set", "day", 1.0)).paper)
        assertEquals(Theme.SUNSET.colors!!.paper, c.at(Tone("set", "day", 0.0)).paper)
        // The card changing doesn't stop the wave from fading along itself.
        assertEquals(true, Style(theme = Theme.WHOLE_DAY, fade = Fade.WAVE).fades)
        assertEquals(true, Style(theme = Theme.CUSTOM, palette = Palette(1, "Mine", Custom.of(Theme.RAINBOW).copy(changes = true)), fade = Fade.WAVE).fades)
        assertEquals(true, Style(fade = Fade.WAVE).fades)
    }

    /** Every theme's card can, so its text and shading have to keep up. */
    @Test fun anyCardCanFollowTheDay() {
        for (t in Theme.entries) for (from in listOf("rise", "set")) for (to in listOf("day", "night")) for (i in 0..20) {
            val c = t.colors ?: continue
            val now = c.at(Tone(from, to, i / 20.0))
            val about = "$t $from $to $i"
            assertTrue(contrast(mix(now.paper, now.ink, QUIET), now.paper) >= 3.5, "$about text")
            now.fill?.let { assertTrue(contrast(now.ink, it) >= 3.5, "$about shading") }
            assertTrue(contrast(now.stripes.firstOrNull() ?: now.line, now.paper) >= 2.95, "$about line")
            assertTrue(contrast(now.dot, now.paper) >= 1.5, "$about dot")
        }
        // By day it's the theme itself.
        val oats = Theme.PLAIN_OATS.colors!!
        val noon = oats.at(Tone("rise", "day", 1.0))
        assertEquals(listOf(oats.paper, oats.ink, oats.fill, oats.dot), listOf(noon.paper, noon.ink, noon.fill, noon.dot))
        // With no card behind it, nothing calls for other text.
        assertEquals(oats.ink, oats.at(Tone("set", "night", 1.0), card = false).ink)
    }

    @Test fun timeOfYear() {
        val s = shown(Sky.SEASONS, Face.SEASON)
        assertEquals(Triple("Winter", "Day 3 of 89", 0), s.steps?.let { Triple(it.big, it.small, it.count) })
        assertEquals("11:56 AM now" to "87 days until spring", s.time to s.fact)
        assertEquals("Winter, day 3 of 89", s.example)
        assertTrue(!s.hasCurve)
        val bar = assertNotNull(s.bar)
        assertTrue(bar.fraction in 0.97..0.98 && bar.tones.size == FADE_STEPS + 1)
        // The mark is on the color of the season it says.
        assertTrue(bar.tones[(bar.fraction * FADE_STEPS).toInt() + 1].let { it.from == "winter" && it.amount == 0.0 })
        // It has its colors whether or not the look fades.
        assertEquals(bar, clock.snapshot(woodstock, Sky.SEASONS, Face.SEASON, noon).bar)
        assertEquals("Summer", shown(Sky.SEASONS, Face.SEASON, place = Place("", "", -33.87, 151.21, "Australia/Sydney")).steps!!.big)
    }

    /** Printed, not checked. */
    @Test fun howLong() {
        shown(Sky.SUN, Face.TIMES)
        for (tones in listOf(false, true)) {
            val start = System.nanoTime()
            repeat(20) { clock.snapshot(woodstock, Sky.SUN, Face.TIMES, noon + it * 60_000, tones = tones) }
            println("tones $tones: ${(System.nanoTime() - start) / 20_000_000} ms")
        }
    }

    private fun max(a: Int, b: Int) = if (a > b) a else b
}
