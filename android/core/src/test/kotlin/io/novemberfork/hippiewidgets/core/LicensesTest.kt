package io.novemberfork.hippiewidgets.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LicensesTest {
    private val dir = File(System.getProperty("licenses"))
    private fun text(name: String) = File(dir, name).readText()

    @Test fun everyLicenseIsPacked() {
        assertTrue(text("omarchy.txt").contains("Copyright (c) David Heinemeier Hansson"))
        assertTrue(text("rhino.txt").contains("Mozilla Public License Version 2.0"))
        assertTrue(text("rhino-notice.txt").contains("the V8 project authors"))
        assertTrue(text("apache.txt").contains("Version 2.0, January 2004"))
    }

    @Test fun rewrappingKeepsEveryWord() {
        for (file in dir.listFiles()!!) {
            val was = file.readText()
            assertEquals(was.split(Regex("\\s+")).filter { it.isNotEmpty() }, unwrapped(was).split(Regex("\\s+")).filter { it.isNotEmpty() })
        }
    }

    @Test fun linesOfAParagraphAreJoined() {
        assertEquals("One two.\n\nThree four.", unwrapped("One\ntwo.\n\n\nThree\nfour.\n"))
        assertEquals("met:\n\n* First part\n* Second part\nAfter", unwrapped("met:\n\n    * First\n      part\n    * Second\n      part\nAfter\n"))
        assertEquals("1. Definitions\n--------------\n\n1.1. \"Contributor\" means", unwrapped("1. Definitions\n--------------\n\n1.1. \"Contributor\"\n    means"))
        assertEquals("(a) You\nand\n(b) me", unwrapped("  (a) You\nand\n  (b) me"))
    }
}
