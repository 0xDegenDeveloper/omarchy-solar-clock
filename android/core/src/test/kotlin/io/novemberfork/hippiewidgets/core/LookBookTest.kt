package io.novemberfork.hippiewidgets.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LookBookTest {
    private class MapSettings(val map: MutableMap<String, String>) : Settings {
        override fun get(key: String): String? = map[key]
        override fun edit(changes: Map<String, String?>) =
            changes.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
    }

    private fun book(vararg old: Pair<String, String>) = LookBook(MapSettings(mutableMapOf(*old)))

    private val home = Place("Virginia Beach", "", 36.85293, -75.97799, "America/New_York")
    private val tokyo = Place("Tokyo", "Japan", 35.6895, 139.69171, "Asia/Tokyo")
    private val book = book()

    @Test fun startsWithOneLook() {
        assertEquals(listOf(Look(1, "My look", null, "sun", 0, Style())), book.looks())
    }

    @Test fun oldSettingsBecomeTheFirstLook() {
        val old = book(
            "name" to "Tokyo", "detail" to "Japan", "latitude" to "35.6895", "longitude" to "139.69171",
            "zone" to "Asia/Tokyo", "view" to "moon", "state" to "2", "background" to "GLASS", "bottomLine" to "HIDDEN",
        )
        val s = old.showing(42)
        assertEquals("My look", s.look.name)
        assertEquals(tokyo, s.look.place)
        assertEquals("moon", s.view)
        assertEquals(1, s.mode)
        assertEquals(Style(background = Background.GLASS, bottomLine = BottomLine.HIDDEN), s.look.style)
    }

    @Test fun looksKeepTheirOwnPlaceAndStyle() {
        val b = book.copy(1)
        assertEquals("My look copy", b.name)
        book.save(b.copy(name = "Lock", place = tokyo, view = "moon", style = Style(ink = InkColor.WHITE)))
        book.save(book.look(1).copy(place = home))
        assertEquals(home, book.look(1).place)
        assertEquals(tokyo, book.look(b.id).place)
        assertEquals(Style(), book.look(1).style)
        assertEquals(listOf("My look", "Lock"), book.looks().map { it.name })
    }

    @Test fun matchPhoneIsKept() {
        book.save(book.look(1).copy(style = Style(ink = InkColor.PHONE)))
        assertEquals(InkColor.PHONE, book.look(1).style.ink)
    }

    @Test fun aThemeIsKept() {
        for (theme in Theme.entries) {
            book.save(book.look(1).copy(style = Style(theme = theme)))
            assertEquals(theme, book.look(1).style.theme)
        }
        assertEquals(Theme.PLAIN, book("theme" to "NOT_A_THEME").look(1).style.theme)
    }

    @Test fun namesAreTidied() {
        book.save(book.look(1).copy(name = "  Home  "))
        assertEquals("Home", book.look(1).name)
        book.save(book.look(1).copy(name = "  "))
        assertEquals("Home", book.look(1).name)
        book.save(book.look(1).copy(name = "x".repeat(40)))
        assertEquals(24, book.look(1).name.length)
    }

    @Test fun tapsStayOnOneWidget() {
        book.assign(10, 1)
        book.assign(11, 1)
        book.tapWave(10)
        assertEquals(1, book.showing(10).state)
        book.tapView(10, "moon")
        assertEquals("moon", book.showing(10).view)
        assertEquals(0, book.showing(10).state)
        book.tapView(10, "moon")
        assertEquals("sun", book.showing(10).view)
        repeat(3) { book.tapWave(10) }
        assertEquals(0, book.showing(10).state)
        assertEquals(Showing(book.look(1), "sun", 0), book.showing(11))
        assertEquals("sun", book.look(1).view)
    }

    @Test fun editsReachWidgets() {
        book.assign(10, 1)
        book.tapWave(10)
        book.save(book.look(1).copy(style = Style(background = Background.NONE)))
        assertEquals(Background.NONE, book.showing(10).look.style.background)
        assertEquals(1, book.showing(10).state) // a style edit keeps the widget's own tap
        book.save(book.look(1).copy(view = "moon"))
        assertEquals("moon", book.showing(10).view)
        assertEquals(0, book.showing(10).state)
        book.tapWave(10)
        book.save(book.look(1).copy(place = tokyo))
        assertEquals(0, book.showing(10).state)
    }

    /** Widgets from before this version have no entry until they're tapped. */
    @Test fun editsReachWidgetsNeverAssigned() {
        book.tapWave(42)
        assertEquals(1, book.showing(42).state)
        book.save(book.look(1).copy(view = "moon"))
        assertEquals(Showing(book.look(1), "moon", 0), book.showing(42))
    }

    @Test fun deletingMovesWidgetsToTheFirst() {
        val b = book.copy(1)
        book.assign(10, b.id)
        book.tapWave(10)
        book.editing = b.id
        assertTrue(book.delete(b.id))
        assertEquals(Showing(book.look(1), "sun", 0), book.showing(10))
        assertEquals(1, book.editing)
        assertFalse(book.delete(1))
        assertTrue(book.copy(1).id != b.id)
    }

    @Test fun restoreHandlesOverlappingIds() {
        val b = book.copy(1)
        book.assign(10, 1)
        book.assign(11, b.id)
        book.restore(intArrayOf(10, 11), intArrayOf(11, 12))
        assertEquals(1, book.showing(11).look.id)
        assertEquals(b.id, book.showing(12).look.id)
    }

    /** 10 was never tapped, so has nothing kept; the old 12 wasn't restored. */
    @Test fun restoredWidgetsDontInheritAnothersLook() {
        val b = book.copy(1)
        book.assign(12, b.id)
        book.restore(intArrayOf(10), intArrayOf(12))
        assertEquals(1, book.showing(12).look.id)
    }

    @Test fun forgottenWidgetsStartOver() {
        val b = book.copy(1)
        book.assign(10, b.id)
        book.forget(10)
        assertEquals(1, book.showing(10).look.id)
    }
}
