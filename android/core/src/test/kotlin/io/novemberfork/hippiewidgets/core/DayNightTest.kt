package io.novemberfork.hippiewidgets.core

import kotlin.test.Test
import kotlin.test.assertEquals

class DayNightTest {
    @Test fun matchesTheDeviceUntilTold() {
        assertEquals(DayNight.MATCH, DayNight.of(null))
        assertEquals(DayNight.MATCH, DayNight.of("DUSK"))
    }

    @Test fun remembersEachChoice() = DayNight.entries.forEach { assertEquals(it, DayNight.of(it.name)) }

    @Test fun onlyMatchLeavesItToTheDevice() {
        assertEquals(listOf(null, false, true), listOf(DayNight.MATCH, DayNight.DAY, DayNight.NIGHT).map { it.night })
    }
}
