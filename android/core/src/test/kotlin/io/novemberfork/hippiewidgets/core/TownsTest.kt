package io.novemberfork.hippiewidgets.core

import java.io.File
import java.time.ZoneId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Against the list the app ships. */
class TownsTest {
    companion object {
        private val towns = Towns(File(System.getProperty("towns")).readBytes())
    }

    private fun first(query: String) = towns.search(query).first().let { "${it.name}, ${it.detail}" }

    @Test fun findsTheObviousTown() {
        assertEquals("Virginia Beach, Virginia, United States", first("virginia b"))
        assertEquals("Paris, Île-de-France, France", first("Paris"))
        assertEquals("San Antonio, Texas, United States", first("san anton"))
        val tokyo = towns.search("tok").first()
        assertEquals("Tokyo", tokyo.name)
        assertEquals("Asia/Tokyo", tokyo.zone)
        assertTrue(abs(tokyo.latitude - 35.69) < 0.05 && abs(tokyo.longitude - 139.69) < 0.05)
    }

    @Test fun accentsAndPunctuationDontMatter() {
        assertEquals("Munich", towns.search("München").first().name)
        assertEquals("Tokyo", towns.search("東京").first().name)
        assertEquals(first("São Paulo"), first("sao paulo"))
        assertEquals(first("St. Louis"), first("st louis"))
        assertEquals("Winston-Salem", towns.search("winston salem").first().name)
    }

    @Test fun aStateOrCountryNarrowsIt() {
        for (q in listOf("Paris, Texas", "paris tx", "paris texas", "Paris, TX")) assertEquals("Paris, Texas, United States", first(q))
        assertEquals("Portland, Maine, United States", first("portland me"))
        assertEquals("Springfield, New Jersey, United States", first("springfield new jersey"))
        assertEquals("Birmingham, England, United Kingdom", first("birmingham, uk"))
        assertEquals("Birmingham, Alabama, United States", first("birmingham, al"))
    }

    @Test fun findsVerySmallTowns() {
        assertEquals("Marfa, Texas, United States", first("marfa"))
        assertTrue(towns.search("Talkeetna").any { it.detail == "Alaska, United States" })
    }

    /** GeoNames has these on a neighbor's clock. */
    @Test fun wrongClocksArePutRight() {
        fun zones(name: String, country: String) = towns.all().filter { it.name == name && it.detail.endsWith(country) }.map { it.zone }.toSet()
        assertEquals(setOf("Pacific/Auckland"), zones("Windsor Park", "New Zealand"))
        assertEquals(setOf("Pacific/Auckland"), zones("Wairau Valley", "New Zealand"))
        assertEquals(setOf("Asia/Brunei"), zones("Kampong Ayer", "Brunei"))
        assertTrue("America/Matamoros" in zones("Valle Hermoso", "Mexico"))
    }

    @Test fun nothingForNothing() {
        assertEquals(emptyList(), towns.search("  "))
        assertEquals(emptyList(), towns.search(","))
        assertEquals(emptyList(), towns.search("qqzzxx"))
        assertEquals(emptyList(), towns.search("\uFFFF"))
        assertTrue(towns.search("s").size <= Towns.MAX_RESULTS)
    }

    /** The file is made by a script, which folds names its own way. */
    @Test fun everyTownIsFoundByItsOwnName() {
        val missed = towns.all().filterNot { t -> towns.has(t.name) }.map { it.name }.toList()
        assertEquals(emptyList(), missed.take(20))
        assertTrue(towns.all().count() > 230_000)
        towns.all().map { it.zone }.toSet().forEach { ZoneId.of(it) }
    }

    @Test fun nearestTown() {
        val (town, km) = towns.nearest(36.85, -75.98)
        assertEquals("Virginia Beach", town.name)
        assertTrue(km < 5, "$km km")
        // Across the date line, and at sea.
        assertTrue(towns.nearest(-16.8, -179.99).second < 100)
        assertTrue(towns.nearest(0.0, -140.0).second > 500)
    }

    @Test fun namesAPlaceAfterItsNearestTown() {
        val here = towns.at(36.8612, -75.9911)
        assertEquals("Virginia Beach", here.name)
        assertEquals("Virginia, United States", here.detail)
        assertEquals("America/New_York", here.zone)
        assertEquals(36.8612, here.latitude)
        // Nowhere near a town: the coordinates are its name.
        assertEquals("0.00, -140.00", towns.at(0.0, -140.0).name)
    }

    @Test fun typedCoordinatesAreAPlace() {
        val typed = towns.search("36.86, -75.99")
        assertEquals(listOf("Virginia Beach"), typed.map { it.name })
        assertEquals(-75.99, typed.first().longitude)
    }

    @Test fun readsCoordinates() {
        assertEquals(36.85 to -75.98, parseCoordinates("36.85, -75.98"))
        assertEquals(36.85 to -75.98, parseCoordinates(" 36.85 -75.98 "))
        assertEquals(36.85 to -75.98, parseCoordinates("36.85° N, 75.98° W"))
        assertEquals(-33.87 to 151.21, parseCoordinates("33.87S 151.21E"))
        for (bad in listOf("", "36.85", "91, 0", "0, 181", "a, b", "1, 2, 3")) assertNull(parseCoordinates(bad), bad)
    }

    /** A phone on the spot knows its time better than the nearest town, if
     *  that town is over a border. */
    @Test fun aPhonesOwnZoneCountsNearABorder() {
        // Dandong looks across the river at Sinuiju, half a kilometer away.
        val river = 40.112 to 124.392
        assertEquals("Asia/Shanghai", towns.zoneAt(river.first, river.second, "Asia/Shanghai"))
        assertEquals("Asia/Pyongyang", towns.zoneAt(river.first, river.second, "Asia/Pyongyang"))
        // Urumqi keeps two times. Phones there are mostly on Beijing's.
        assertEquals("Asia/Shanghai", towns.zoneAt(43.80, 87.60, "Asia/Shanghai"))
        assertEquals("Asia/Urumqi", towns.zoneAt(43.80, 87.60, "Asia/Urumqi"))
        // Far from home, the place decides.
        assertEquals("America/New_York", towns.zoneAt(40.71, -74.0, "Asia/Tokyo"))
        assertEquals("America/New_York", towns.zoneAt(40.71, -74.0, "Asia/Shanghai"))
    }
}
