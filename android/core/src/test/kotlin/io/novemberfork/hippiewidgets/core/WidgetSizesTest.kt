package io.novemberfork.hippiewidgets.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WidgetSizesTest {
    private val pixel9 = WidgetSize(411, 923)

    /** What Android shows: the biggest that fits, or else the smallest. */
    private fun shown(sizes: List<WidgetSize>, slot: WidgetSize) =
        sizes.filter { it.width <= slot.width && it.height <= slot.height }.maxByOrNull { it.width * it.height }
            ?: sizes.minBy { it.width * it.height }

    @Test fun staysUnderAndroidsPictureLimit() {
        for (screen in listOf(pixel9, WidgetSize(360, 640), WidgetSize(320, 480), WidgetSize(800, 1280), WidgetSize(923, 411))) {
            val area = guessSizes(screen, emptyList()).sumOf { it.width * it.height }
            assertTrue(area <= 1.4 * screen.width * screen.height, "$screen: $area")
        }
    }

    @Test fun nearlyFillsCommonSlots() {
        val sizes = guessSizes(pixel9, emptyList())
        for (slot in listOf(WidgetSize(315, 235), WidgetSize(315, 160), WidgetSize(390, 205), WidgetSize(385, 115))) {
            val s = shown(sizes, slot)
            assertTrue(s.width >= slot.width * 0.9 && s.height >= slot.height * 0.9, "$slot: $s")
        }
    }

    /** Another widget's real size is the best guess there is. */
    @Test fun includesSizesOtherWidgetsHave() {
        val known = WidgetSize(333, 222)
        assertEquals(known, shown(guessSizes(pixel9, listOf(known, known)), known))
        assertEquals(1, guessSizes(pixel9, listOf(known, known)).count { it == known })
    }

    @Test fun alwaysHasOneSmallEnoughForTheSmallestWidget() {
        for (screen in listOf(pixel9, WidgetSize(320, 480))) {
            val many = (0..20).map { WidgetSize(300 + it, 300) }
            assertTrue(guessSizes(screen, many).any { it.width <= 180 && it.height <= 100 })
        }
    }
}
