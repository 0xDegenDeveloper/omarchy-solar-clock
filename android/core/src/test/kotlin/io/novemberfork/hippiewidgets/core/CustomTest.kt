package io.novemberfork.hippiewidgets.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Colours of someone's own. */
class CustomTest {
    private val themes = Theme.entries.filter { it.colors != null }
    private val tones = listOf("rise", "set").flatMap { a -> listOf("day", "night").flatMap { b -> (0..4).map { Tone(a, b, it / 4.0) } } }

    private fun ThemeColors.all() = listOf(paper, ink, line, fill, dot, accent, stripes, dark)

    /** Any theme that comes with the app could have been made here. */
    @Test fun everyThemeCanBeMade() {
        assertEquals(16, themes.size)
        for (t in themes) {
            val made = Style(theme = Theme.CUSTOM, custom = Custom.of(t))
            val own = Style(theme = t)
            assertEquals(own.colors!!.all(), made.colors!!.all(), t.label)
            assertEquals(own.shades to own.changes, made.shades to made.changes, t.label)
            assertEquals(own.copy(fade = Fade.WAVE).fades, made.copy(fade = Fade.WAVE).fades, t.label)
            for (tone in tones) {
                assertEquals(own.colors!!.layersAt(tone, own.colors!!.paper), made.colors!!.layersAt(tone, made.colors!!.paper), t.label)
                assertEquals(own.colors!!.at(tone).all(), made.colors!!.at(tone).all(), t.label)
            }
            assertEquals(emptyList(), Custom.of(t).problems(), t.label)
        }
        assertEquals(emptyList(), Custom.of(Theme.PLAIN).problems())
    }

    @Test fun itIsKeptAsText() {
        for (t in Theme.entries) assertEquals(Custom.of(t), Custom.from(Custom.of(t).text()), t.label)
        for (bad in listOf(null, "", "card=17595C", "card=zz;text=000000;dot=000000;layers=000000", "card=000000;text=FFFFFF;dot=FFFFFF;layers=")) assertNull(Custom.from(bad), "$bad")
        // More layers than there's room for.
        assertEquals(Custom.MOST, Custom.from("card=000000;text=FFFFFF;dot=FFFFFF;layers=" + List(12) { "FF0000" }.joinToString(","))!!.layers.size)
    }

    @Test fun oneToSevenLayers() {
        var c = Custom.of(Theme.ALMANAC)
        assertEquals(listOf("Card", "Text", "Dot", "Line", "Shading"), c.parts().map { it.label })
        repeat(10) { c = c.withLayer() }
        assertEquals(7, c.layers.size)
        assertEquals(listOf("Card", "Text", "Dot") + (1..7).map { "Layer $it" }, c.parts().map { it.label })
        assertNull(c.colors.fill)
        c = c.without(0)
        assertEquals(6, c.layers.size)
        repeat(10) { c = c.without(0) }
        assertEquals(1, c.layers.size)
    }

    @Test fun eachPartHasItsColour() {
        for (start in listOf(Theme.ALMANAC, Theme.RAINBOW)) for (part in Custom.of(start).parts()) {
            val c = part.with(Custom.of(start), 0xFF123456.toInt())
            for (other in c.parts()) assertEquals(if (other.label == part.label) 0xFF123456.toInt() else other.color(Custom.of(start)), other.color(c), "${part.label} ${other.label}")
        }
    }

    @Test fun itSaysWhatIsHardToSee() {
        val van = Custom.of(Theme.SUNSET_VAN)
        assertEquals(1, van.copy(ink = van.paper).problems().size)
        assertEquals(1, van.copy(layers = listOf(van.paper) + van.layers).problems().size)
        // The dot has a ring of the card's colour round it.
        assertEquals(1, van.copy(dot = van.paper).problems().size)
        // Dark text is fine by day and gone by night.
        val oats = Custom.of(Theme.PLAIN_OATS)
        assertTrue(oats.copy(changes = true).problems().isNotEmpty())
        val shaded = Custom.of(Theme.ALMANAC)
        assertEquals(1, shaded.copy(fill = shaded.ink).problems().size)
    }

    /** Only colours that can't be had again with a tap are worth asking about. */
    @Test fun itKnowsWhatWouldBeLost() {
        for (t in Theme.entries) assertEquals(false, Custom.of(t).handMade, t.label)
        val rainbow = Custom.of(Theme.RAINBOW)
        assertTrue(rainbow.without(1).handMade)
        assertTrue(rainbow.copy(changes = true).handMade)
        // A layer just added comes back the same; one with its own colour doesn't.
        val more = rainbow.without(1).withLayer()
        assertEquals(false, more.losesLayer(6))
        assertTrue(more.losesLayer(0))
        assertTrue(rainbow.losesLayer(1))
        assertEquals(false, Custom.of(Theme.ALMANAC).losesLayer(0))
        // Shading, the same way.
        val line = Custom.of(Theme.ALMANAC).copy(fill = null)
        assertEquals(false, line.losesShading)
        assertEquals(false, line.withShading().losesShading)
        assertTrue(line.withShading().copy(fill = 0xFF123456.toInt()).losesShading)
        assertEquals(emptyList(), line.withShading().problems())
    }

    @Test fun fixingSaysWhatItChanges() {
        val van = Custom.of(Theme.SUNSET_VAN)
        assertEquals(emptyList(), van.fixes())
        assertEquals(listOf("Text"), van.copy(ink = van.paper).fixes())
        assertEquals(listOf("Text", "Dot"), van.copy(ink = van.paper, dot = van.paper).fixes())
    }

    /** Without a solid card, the wallpaper is what text has to show on. */
    @Test fun textIsCheckedOnTheWallpaper() {
        val almanac = Custom.of(Theme.ALMANAC)
        val night = 0xFF101020.toInt()
        val noon = 0xFFF0F4FF.toInt()
        assertEquals(1, almanac.problems(Custom.Wall(night, 0f)).size)
        assertEquals(emptyList(), almanac.problems(Custom.Wall(noon, 0f)))
        // There's no card for the time of day to change.
        assertEquals(emptyList(), almanac.copy(fill = null, changes = true).problems(Custom.Wall(noon, 0f)))
        // But its shading still changes.
        assertEquals(listOf("The text is hard to read on the shading, at least some of the day."), almanac.copy(changes = true).problems(Custom.Wall(noon, 0f)))
        // Enough of a pale card makes up for a dark wallpaper.
        assertEquals(emptyList(), almanac.problems(Custom.Wall(night, 0.9f)))
        assertTrue(listOf("Text", "Shading").containsAll(almanac.fixes(Custom.Wall(night, 0f))))
        // A card that isn't there can't hide a line or a dot.
        val van = Custom.of(Theme.SUNSET_VAN)
        assertEquals(emptyList(), van.copy(layers = listOf(van.paper), dot = van.paper, fill = null).problems(Custom.Wall(night, 0f)))
        val dice = Random(9)
        repeat(400) { i ->
            fun any() = dice.nextInt() or 0xFF000000.toInt()
            val c = Custom(any(), any(), any(), List(1 + i % 7) { any() }, if (i % 3 == 0) any() else null, i % 2 == 0)
            val wall = Custom.Wall(any(), listOf(0f, 0.25f, 0.5f)[i % 3])
            val fixed = c.fixed(wall)
            assertEquals(emptyList(), fixed.problems(wall), "$c on $wall -> $fixed")
            assertEquals(listOf(c.paper, c.dot, c.layers), listOf(fixed.paper, fixed.dot, fixed.layers))
        }
    }

    /** And can put it right, whatever was picked. */
    @Test fun anythingCanBeFixed() {
        val dice = Random(7)
        repeat(400) { i ->
            fun any() = dice.nextInt() or 0xFF000000.toInt()
            val c = Custom(any(), any(), any(), List(1 + i % 7) { any() }, if (i % 3 == 0) any() else null, i % 2 == 0)
            val fixed = c.fixed()
            assertEquals(emptyList(), fixed.problems(), "$c -> $fixed")
            assertEquals(c.paper to c.layers.drop(1), fixed.paper to fixed.layers.drop(1))
        }
        for (t in Theme.entries) assertEquals(Custom.of(t), Custom.of(t).fixed(), t.label)
    }
}
