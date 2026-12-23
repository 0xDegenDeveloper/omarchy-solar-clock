package io.novemberfork.hippiewidgets.core

import kotlin.math.min

/** A size in dp. */
data class WidgetSize(val width: Int, val height: Int)

/**
 * Sizes to draw when the launcher hasn't said how big the widget is (Niagara
 * doesn't until its home screen is next laid out). Android shows the biggest
 * that fits. The sizes our other widgets have come first, then common ones.
 *
 * Android refuses a widget whose pictures hold more than 1.5 screens' worth
 * of pixels, so this stops short of that.
 */
fun guessSizes(screen: WidgetSize, others: List<WidgetSize>): List<WidgetSize> {
    val short = min(min(screen.width, screen.height), 420)
    val wide = short * 93 / 100
    val narrow = short * 76 / 100
    val common = listOf(
        WidgetSize(narrow, 150), WidgetSize(wide, 150), WidgetSize(narrow, 230), WidgetSize(wide, 200),
        WidgetSize(narrow, 190), WidgetSize(wide, 110), WidgetSize(narrow, 110), WidgetSize(wide, 230),
    )
    var room = screen.width * screen.height * 7 / 5
    return (listOf(WidgetSize(180, 100)) + others + common).distinct().filter {
        val area = it.width * it.height
        (area <= room).also { fits -> if (fits) room -= area }
    }
}
