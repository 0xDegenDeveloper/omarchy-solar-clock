package io.novemberfork.hippiewidgets.core

import kotlin.math.abs

/** How strongly the place and the bottom line are drawn on a theme. */
const val QUIET = 0.85

/**
 * A theme's colours, opaque ARGB. `fill` shades between the wave and the
 * horizon. `stripes` replace the line: bands under the wave, the first along
 * its top edge.
 */
class ThemeColors(
    paper: Long, ink: Long, line: Long = ink, fill: Long? = null, dot: Long = ink, stripes: List<Long> = emptyList(),
) {
    val paper = opaque(paper)
    val ink = opaque(ink)
    val line = opaque(line)
    val fill = fill?.let(::opaque)
    val dot = opaque(dot)
    val stripes = stripes.map(::opaque)

    /** Whether the card is darker than its text. */
    val dark: Boolean = weight(this.paper) < weight(this.ink)

    /** What picks one thing out from the rest: a stripe that shows up on the
     *  card, or else whichever of the dot and the line isn't the text's colour. */
    val accent: Int = listOfNotNull(this.stripes.getOrNull(2), this.stripes.getOrNull(1))
        .firstOrNull { abs(weight(it) - weight(this.paper)) > 300 } ?: if (this.dot == this.ink) this.line else this.dot

    /** Whether what the text sits on is dark: the theme's own card, or the
     *  wallpaper when most of it shows. */
    fun darkBehind(background: Background, darkWallpaper: Boolean): Boolean =
        if (background == Background.SOLID || background == Background.SMOKED) dark else darkWallpaper

    /** The text's colour. Off its card, the theme's text and card colours
     *  trade places if the wallpaper calls for it. */
    fun textOn(background: Background, darkWallpaper: Boolean): Int =
        if (darkBehind(background, darkWallpaper) == dark) ink else paper

    /** Roughly how light a colour looks. */
    private fun weight(c: Int) = 3 * (c shr 16 and 255) + 6 * (c shr 8 and 255) + (c and 255)

    private fun opaque(rgb: Long) = (rgb or 0xFF000000).toInt()
}

/** Ready-made colours for a look. PLAIN has none: it uses the look's own
 *  colour setting. Stored by enum name. */
enum class Theme(override val label: String, val colors: ThemeColors?) : Choice {
    PLAIN("Plain", null),
    SUNSET_VAN("Sunset Van", ThemeColors(0x17595C, 0xFFF1CF, dot = 0xFFFFFF, stripes = listOf(0xFFF1CF, 0xF7C548, 0xEF7B26, 0xC93F17))),
    SHAG_CARPET("Shag Carpet", ThemeColors(0x7A2E12, 0xFFE3B0, dot = 0xFFFFFF, stripes = listOf(0xF7C548, 0xEF7B26, 0xD9531E))),
    AVOCADO_FRIDGE("Avocado Fridge", ThemeColors(0x56611F, 0xFFF6D6, dot = 0xFFFFFF, stripes = listOf(0xFFF1CF, 0xD8DB7A, 0x3F4A14))),
    DESERT_MOTEL("Desert Motel", ThemeColors(0xFFE9C2, 0x3A190C, stripes = listOf(0x17595C, 0xEF7B26, 0xC93F17))),
    SUNRISE("Sunrise", ThemeColors(0x24407A, 0xFFF3E0, dot = 0xFFFFFF, stripes = listOf(0xFFE48A, 0xFFB05C, 0xFF7F8E, 0xF49AC8, 0x8DB8F5))),
    SUNSET("Sunset", ThemeColors(0x35184F, 0xFFEBD0, dot = 0xFFFFFF, stripes = listOf(0xFFD25A, 0xFF9A3D, 0xF2603F, 0xC23A6B, 0x8444A8))),
    WHOLE_DAY("Whole Day", ThemeColors(0x1D5F96, 0xFFFFFF, stripes = listOf(0xFFFFFF, 0xFFF0A8, 0xFFD84A, 0x8FD0F5))),
    RAINBOW("Rainbow", ThemeColors(0x1B1B2F, 0xFFFFFF, stripes = listOf(0xFF5A5F, 0xFF9A3D, 0xFFD84A, 0x5CC46B, 0x3FA7E0, 0x6A7BF0, 0xB06BE0))),
    ALMANAC("Almanac", ThemeColors(0xF1F5E6, 0x123F31, fill = 0xC9DDC0, dot = 0xE8562F)),
    FIELD_NOTES("Field Notes", ThemeColors(0xFFFFFF, 0x1C2B26, dot = 0xE8562F)),
    NIGHT_SHIFT("Night Shift", ThemeColors(0x0B1F2A, 0xCFE3EA, fill = 0x1D4152, dot = 0xFF8B6B)),
    PLAIN_OATS("Plain Oats", ThemeColors(0xD9C9A3, 0x3B2E17, fill = 0xC2AE80, dot = 0x8A2F12)),
    FLOWER_POWER("Flower Power", ThemeColors(0x34083A, 0xFFE9F1, line = 0xFFD84A, fill = 0x7A1C6B, dot = 0xFF9A2E)),
    MAIN_STAGE("Main Stage", ThemeColors(0xFF9A2E, 0x34083A, fill = 0xFF5A9E, dot = 0xFFF3C4)),
    LAVA_LAMP("Lava Lamp", ThemeColors(0x5B1260, 0xFFD9E8, line = 0xFF6A3D, fill = 0xB4236F, dot = 0xFFD84A)),
    DAISY_CHAIN("Daisy Chain", ThemeColors(0xFFFFFF, 0x34083A, line = 0xE0357F, fill = 0xFFE27A)),

    /** The look has its own: `Style.custom`. */
    CUSTOM("Custom", null);

    /** Whether the wave can be shaded or not. A theme without a shading
     *  colour has one way to draw it. */
    val shades: Boolean get() = colors == null || colors.fill != null

    /** Whether the whole card changes with the time of day (`ThemeColors.at`). */
    val changes: Boolean get() = this == WHOLE_DAY
}
