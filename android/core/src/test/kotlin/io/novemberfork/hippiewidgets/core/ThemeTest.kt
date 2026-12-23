package io.novemberfork.hippiewidgets.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThemeTest {
    private fun channels(c: Int) = listOf(c shr 16 and 255, c shr 8 and 255, c and 255)

    private fun light(rgb: List<Double>): Double {
        val (r, g, b) = rgb.map { v -> (v / 255).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) } }
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** WCAG contrast of a colour laid over another at some opacity. */
    private fun contrast(top: Int, under: Int, opacity: Double = 1.0): Double {
        val u = channels(under).map { it.toDouble() }
        val a = light(channels(top).zip(u) { t, b -> t * opacity + b * (1 - opacity) })
        val b = light(u)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    @Test fun plainBringsNoColours() = assertNull(Theme.PLAIN.colors)

    @Test fun everyOtherThemeIsReadable() {
        assertEquals(16, Theme.entries.count { it.colors != null })
        val faults = mutableListOf<String>()
        for (theme in Theme.entries) {
            val c = theme.colors ?: continue
            fun check(what: String, ratio: Double, least: Double) {
                if (ratio < least) faults += "${theme.label} $what %.2f < $least".format(ratio)
            }
            check("text", contrast(c.ink, c.paper), 4.5)
            // The bottom line and the place are drawn a little faint.
            check("quiet text", contrast(c.ink, c.paper, QUIET), 4.5)
            check("wave", contrast(c.stripes.firstOrNull() ?: c.line, c.paper), 3.0)
            c.fill?.let { check("text on the shading", contrast(c.ink, it), 4.5) }
        }
        assertEquals(emptyList(), faults)
    }

    @Test fun textSuitsWhatIsBehindIt() {
        for (theme in Theme.entries) {
            val c = theme.colors ?: continue
            // Its own card: its own text, whatever the wallpaper.
            for (own in listOf(Background.SOLID, Background.SMOKED)) for (dark in listOf(true, false)) {
                assertEquals(c.ink, c.textOn(own, dark), theme.label)
            }
            // The wallpaper shows: light text on dark, dark on light.
            for (bare in listOf(Background.GLASS, Background.NONE)) {
                val onDark = c.textOn(bare, true)
                val onLight = c.textOn(bare, false)
                assertEquals(setOf(c.ink, c.paper), setOf(onDark, onLight), theme.label)
                assertTrue(light(channels(onDark).map { it.toDouble() }) > light(channels(onLight).map { it.toDouble() }), theme.label)
            }
        }
    }

    /** Only these have two versions of the wave to choose between. */
    @Test fun shadingIsOfferedWhereItShows() {
        val without = Theme.entries.filterNot { it.shades }
        assertEquals(listOf(Theme.SUNSET_VAN, Theme.SHAG_CARPET, Theme.AVOCADO_FRIDGE, Theme.DESERT_MOTEL, Theme.SUNRISE, Theme.SUNSET, Theme.WHOLE_DAY, Theme.RAINBOW, Theme.FIELD_NOTES), without)
        for (t in without) for (s in Shading.entries) assertEquals(false, Style(theme = t, shading = s).shaded, t.label)
        assertEquals(true, Style(theme = Theme.ALMANAC).shaded)
        assertEquals(false, Style(theme = Theme.ALMANAC, shading = Shading.LINE).shaded)
    }

    @Test fun labelsAreDifferent() = assertTrue(Theme.entries.map { it.label }.toSet().size == Theme.entries.size)
}
