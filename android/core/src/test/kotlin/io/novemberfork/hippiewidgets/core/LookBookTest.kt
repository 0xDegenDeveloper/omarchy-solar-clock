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
    private val moonFirst = startingSkies().reversed()

    @Test fun startsWithOneLook() {
        assertEquals(listOf(Look(1, "My look", null, startingSkies(), Style())), book.looks())
    }

    @Test fun oldSettingsBecomeTheFirstLook() {
        val old = book(
            "name" to "Tokyo", "detail" to "Japan", "latitude" to "35.6895", "longitude" to "139.69171",
            "zone" to "Asia/Tokyo", "view" to "moon", "state" to "2", "background" to "GLASS", "bottomLine" to "HIDDEN",
        )
        val s = old.showing(42)
        assertEquals("My look", s.look.name)
        assertEquals(tokyo, s.look.place)
        // It opened on the moon's third view, with no line under it.
        assertEquals(Sky.MOON to Face.MONTH, s.sky to s.face)
        assertEquals(Face.TIMES, s.waveTapped().face)
        assertEquals(listOf(Sky.MOON, Sky.SUN), s.buttons)
        assertTrue(s.look.skies.none { it.time || it.fact })
        assertEquals(Style(background = Background.GLASS), s.look.style)
    }

    @Test fun looksKeepTheirOwnPlaceAndStyle() {
        val b = book.copy(1)
        assertEquals("My look copy", b.name)
        book.save(b.copy(name = "Lock", place = tokyo, skies = moonFirst, style = Style(ink = InkColor.WHITE)))
        book.save(book.look(1).copy(place = home))
        assertEquals(home, book.look(1).place)
        assertEquals(tokyo, book.look(b.id).place)
        assertEquals(moonFirst, book.look(b.id).skies)
        assertEquals(Style(), book.look(1).style)
        assertEquals(listOf("My look", "Lock"), book.looks().map { it.name })
    }

    @Test fun theDotIsKept() {
        assertEquals(Dot.PLAIN, book.look(1).style.dot)
        for (dot in Dot.entries) {
            book.save(book.look(1).copy(style = Style(dot = dot)))
            assertEquals(dot, book.look(1).style.dot)
        }
        // One there used to be, which is now an app icon only.
        assertEquals(Dot.SUNSET, book("looks" to "1", "look.1.dot" to "CLASSIC").look(1).style.dot)
    }

    /** One view can have a theme and a dot apart from the rest of its look. */
    @Test fun aViewCanHaveItsOwnTheme() {
        val rainbow = Style(theme = Theme.RAINBOW, dot = Dot.SUNSET, font = TextFont.MONO, background = Background.SMOKED)
        val look = book.look(1).copy(style = rainbow).wearing(Sky.MOON, Own(Theme.FIELD_NOTES, Dot.PLAIN))
        book.save(look)
        assertEquals(look, book.look(1))
        assertEquals(look.skies, book.copy(1).skies)
        assertEquals(rainbow, look.styleOf(Sky.SUN))
        assertEquals(rainbow.copy(theme = Theme.FIELD_NOTES, dot = Dot.PLAIN), look.styleOf(Sky.MOON))
        assertEquals(look.styleOf(Sky.MOON), look.open(Sky.MOON).style)
        // The rest changes without it, but for what they share.
        val later = look.copy(style = rainbow.wearing(Theme.ALMANAC).copy(font = TextFont.SANS))
        assertEquals(Theme.FIELD_NOTES to TextFont.SANS, later.styleOf(Sky.MOON).let { it.theme to it.font })
        // Put back with the rest, it's remembered for next time.
        val same = look.wearing(Sky.MOON, look.of(Sky.MOON).own!!.copy(on = false))
        book.save(same)
        assertEquals(rainbow, book.look(1).styleOf(Sky.MOON))
        assertEquals(Theme.FIELD_NOTES, book.look(1).of(Sky.MOON).own?.theme)
        // One this version doesn't know is as the rest.
        assertEquals(null, skiesFrom("MOON+ TIMES+ own+ theme=PLAID+ dot=PLAIN+")!!.first().own)
    }

    /** Any theme's card can follow the day, and only Whole Day's does unasked. */
    @Test fun theCardFollowingTheDayIsKept() {
        fun kept(s: Style): Style { book.save(book.look(1).copy(style = s)); return book.look(1).style }
        assertEquals(false, kept(Style(theme = Theme.RAINBOW)).changes)
        assertEquals(true, kept(Style(theme = Theme.WHOLE_DAY)).changes)
        val rainbow = kept(Style(theme = Theme.RAINBOW).following(true))
        assertEquals(true, rainbow.changes)
        assertEquals(true, kept(rainbow.wearing(Theme.ALMANAC)).changes)
        val still = kept(Style(theme = Theme.WHOLE_DAY).following(false))
        assertEquals(false, still.changes)
        // Whole Day is itself again when it's picked again.
        assertEquals(true, kept(still.wearing(Theme.RAINBOW).wearing(Theme.WHOLE_DAY)).changes)
        // A look's own colours keep it with them, as they always have.
        val own = kept(Style(theme = Theme.CUSTOM, custom = Custom.of(Theme.RAINBOW)).following(true))
        assertEquals(true, own.changes && own.custom!!.changes)
        // Plain has no card of its own to change.
        assertEquals(false, kept(Style().following(true)).changes)
    }

    /** Someone's own colours stay with the look, even while it wears a theme. */
    @Test fun customColoursAreKept() {
        val own = Custom.of(Theme.RAINBOW)
        assertEquals(null, book.look(1).style.custom)
        book.save(book.look(1).copy(style = Style(theme = Theme.CUSTOM, custom = own)))
        assertEquals(Style(theme = Theme.CUSTOM, custom = own), book.look(1).style)
        assertEquals(own, book.copy(1).style.custom)
        book.save(book.look(1).let { it.copy(style = it.style.copy(theme = Theme.ALMANAC)) })
        assertEquals(own, book.look(1).style.custom)
        assertEquals(Theme.ALMANAC.colors, book.look(1).style.colors)
        // Without any, it's as Plain as it gets.
        assertEquals(null, Style(theme = Theme.CUSTOM).colors)
    }

    /** Places found by location used to be kept without a zone. */
    @Test fun missingZonesAreFilledIn() {
        val b = book.copy(1)
        book.save(book.look(1).copy(place = home.copy(zone = "")))
        book.save(b.copy(place = tokyo))
        book.assign(7, 1)
        book.tapWave(7)
        val shown = book.showing(7).face
        var asked = 0
        fun find(lat: Double, lon: Double): String { asked++; assertEquals(home.latitude to home.longitude, lat to lon); return home.zone }
        book.fillZones(::find)
        assertEquals(home, book.look(1).place)
        assertEquals(tokyo, book.look(b.id).place)
        assertEquals(shown, book.showing(7).face)
        book.fillZones(::find)
        assertEquals(1, asked)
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

    /** Looks and widgets saved by 0.7 and before. */
    @Test fun olderLooksAndTapsCarryOver() {
        val old = book(
            "looks" to "1,2", "nextLook" to "3", "look.1.view" to "sun", "look.1.state" to "1", "look.2.view" to "moon",
            "look.2.bottomLine" to "HIDDEN", "widgets" to "10,11", "widget.10.look" to "1", "widget.10.view" to "moon",
            "widget.10.state" to "2", "widget.11.look" to "2",
        )
        assertEquals(Sky.SUN to Face.COUNTDOWN, old.look(1).opening().let { it.sky to it.face })
        assertEquals(Sky.MOON to Face.MONTH, old.showing(10).let { it.sky to it.face })
        assertEquals(Sky.MOON to Face.TIMES, old.showing(11).let { it.sky to it.face })
        assertTrue(old.look(1).skies.all { it.time && it.fact && it.on == (it.sky != Sky.SEASONS) })
        assertTrue(old.look(2).skies.none { it.time || it.fact })
        val before = old.look(2)
        old.save(before)
        assertEquals(before, old.look(2))
    }

    @Test fun tapsStayOnOneWidget() {
        book.assign(10, 1)
        book.assign(11, 1)
        book.tapWave(10)
        assertEquals(Face.COUNTDOWN, book.showing(10).face)
        book.tapSky(10, Sky.MOON)
        assertEquals(Sky.MOON to Face.TIMES, book.showing(10).let { it.sky to it.face })
        book.tapSky(10, Sky.MOON)
        assertEquals(Sky.SUN, book.showing(10).sky)
        repeat(3) { book.tapWave(10) }
        assertEquals(Face.TIMES, book.showing(10).face)
        assertEquals(book.look(1).opening(), book.showing(11))
    }

    @Test fun editsReachWidgets() {
        book.assign(10, 1)
        book.tapWave(10)
        book.save(book.look(1).copy(style = Style(background = Background.NONE)))
        assertEquals(Background.NONE, book.showing(10).look.style.background)
        assertEquals(Face.COUNTDOWN, book.showing(10).face) // a style edit keeps the widget's own tap
        book.save(book.look(1).lines(Sky.SUN, time = false, fact = true))
        assertEquals(Face.COUNTDOWN, book.showing(10).face)
        book.save(book.look(1).copy(skies = moonFirst))
        assertEquals(Sky.MOON to Face.TIMES, book.showing(10).let { it.sky to it.face })
        book.tapWave(10)
        book.save(book.look(1).copy(place = tokyo))
        assertEquals(Face.TIMES, book.showing(10).face)
    }

    @Test fun aWidgetLeavesWhatIsTurnedOff() {
        book.assign(10, 1)
        book.tapWave(10)
        book.save(book.look(1).toggled(Sky.SUN, Face.COUNTDOWN)!!)
        assertEquals(Face.TIMES, book.showing(10).face)
        book.tapSky(10, Sky.MOON)
        book.save(book.look(1).toggled(Sky.MOON)!!)
        assertEquals(book.look(1).opening(), book.showing(10))
    }

    /** Widgets from before this version have no entry until they're tapped. */
    @Test fun editsReachWidgetsNeverAssigned() {
        book.tapWave(42)
        assertEquals(Face.COUNTDOWN, book.showing(42).face)
        book.save(book.look(1).copy(skies = moonFirst))
        assertEquals(book.look(1).opening(), book.showing(42))
    }

    /** Numbered by the names in use now, not by how many there have been. */
    @Test fun newNamesAreTheFirstFree() {
        assertEquals("My look 2", book.fresh(1).name)
        assertEquals("My look 3", book.fresh(1).name)
        book.delete(2)
        assertEquals("My look 2", book.fresh(1).name)
        book.save(book.look(1).copy(name = "Home"))
        assertEquals("My look", book.fresh(1).name)
        assertEquals("Home copy", book.copy(1).name)
        assertEquals("Home copy 2", book.copy(1).name)
        // However the name was typed.
        book.save(book.look(1).copy(name = "my LOOK 4"))
        assertEquals("My look 5", book.fresh(1).name)
    }

    @Test fun numbersFitOnLongNames() {
        book.save(book.look(1).copy(name = "x".repeat(24)))
        assertEquals("x".repeat(22) + " 2", book.copy(1).name)
        assertEquals("x".repeat(22) + " 3", book.copy(1).name)
    }

    @Test fun aFreshLookKeepsOnlyThePlace() {
        book.save(book.look(1).copy(place = tokyo, skies = moonFirst, style = Style(theme = Theme.ALMANAC)))
        val fresh = book.fresh(1)
        assertEquals(Look(2, "My look 2", tokyo, startingSkies(), Style()), fresh)
        assertEquals(fresh, book.look(2))
        assertEquals(book.look(1).copy(id = 3, name = "My look copy"), book.copy(1))
    }

    @Test fun deletingMovesWidgetsToTheFirst() {
        val b = book.copy(1)
        book.assign(10, b.id)
        book.tapWave(10)
        book.editing = b.id
        assertTrue(book.delete(b.id))
        assertEquals(book.look(1).opening(), book.showing(10))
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
