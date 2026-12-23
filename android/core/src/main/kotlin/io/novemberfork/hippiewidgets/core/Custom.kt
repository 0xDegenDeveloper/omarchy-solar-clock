package io.novemberfork.hippiewidgets.core

/**
 * Colours of someone's own, opaque ARGB: anything a theme that comes with the
 * app can be. One layer is a line, which can have shading under it; more are
 * bands. `changes` has the card follow the day, as Whole Day's does.
 */
data class Custom(
    val paper: Int, val ink: Int, val dot: Int, val layers: List<Int>, val fill: Int? = null, val changes: Boolean = false,
) {
    val colors: ThemeColors
        get() = if (layers.size == 1) ThemeColors(rgb(paper), rgb(ink), rgb(layers[0]), fill?.let(::rgb), rgb(dot))
            else ThemeColors(rgb(paper), rgb(ink), dot = rgb(dot), stripes = layers.map(::rgb))

    /** Each colour there is to pick, by name. */
    class Part(val label: String, val color: (Custom) -> Int, val with: (Custom, Int) -> Custom)

    fun parts(): List<Part> = listOf(
        Part("Card", { it.paper }) { c, v -> c.copy(paper = v) },
        Part("Text", { it.ink }) { c, v -> c.copy(ink = v) },
        Part("Dot", { it.dot }) { c, v -> c.copy(dot = v) },
    ) + layers.indices.map { i ->
        Part(if (layers.size == 1) "Line" else "Layer ${i + 1}", { it.layers[i] }) { c, v -> c.copy(layers = c.layers.toMutableList().also { it[i] = v }) }
    } + if (layers.size == 1 && fill != null) listOf(Part("Shading", { it.fill ?: it.paper }) { c, v -> c.copy(fill = v) }) else emptyList()

    /** One more at the bottom, a little nearer the card than the last. */
    fun withLayer(): Custom = if (layers.size >= MOST) this else copy(layers = layers + mix(layers.last(), paper, 0.25))

    fun without(layer: Int): Custom = if (layers.size == 1) this else copy(layers = layers.filterIndexed { i, _ -> i != layer })

    /** With shading between the line and the card, nearer the card. */
    fun withShading(): Custom = copy(fill = mix(paper, layers[0], 0.25)).fixed()

    /** Whether these are nobody else's: no theme has them to start from again. */
    val handMade: Boolean get() = Theme.entries.none { of(it).copy(changes = changes) == this }

    /** Whether adding one back wouldn't bring back what removing it took. */
    fun losesLayer(layer: Int): Boolean = layers.size > 1 && without(layer).withLayer() != this
    val losesShading: Boolean get() = fill != null && copy(fill = null).withShading() != this

    /** The parts that fixing it gives another colour. */
    fun fixes(wall: Wall? = null): List<String> = fixed(wall).let { f -> parts().filter { it.color(this) != it.color(f) }.map { it.label } }

    /** Its colours at every time of day, or the one way it always is. */
    private fun ways(wall: Wall?): List<ThemeColors> = // As picked, too: text that turns to suit the time would hide that it
        // can't be read on its own card.
        listOf(colors) + if (!changes) emptyList() else TIMES.map { colors.at(it, card = wall?.opacity != 0f) }

    /** The wallpaper's main colour, and how much of the card covers it. */
    data class Wall(val color: Int, val opacity: Float)

    private fun Wall?.behind(card: Int) = if (this == null) card else mix(color, card, opacity.toDouble())

    /** What would be hard to see, in words. With a wall, there's no solid card,
     *  and only the text needs one. */
    fun problems(wall: Wall? = null): List<String> {
        val ways = ways(wall)
        val when_ = if (changes) ", at least some of the day" else ""
        val text = ways.any { !it.textShows(wall) }
        val shade = "The text is hard to read on the shading$when_.".takeIf { ways.any { w -> w.fill?.let { contrast(w.ink, it) < READABLE } == true } }
        if (wall != null) return listOfNotNull("The text is hard to read with your wallpaper behind it${if (wall.opacity == 0f) "" else when_}.".takeIf { text }, shade)
        return listOfNotNull(
            "The text is hard to read on this card$when_.".takeIf { text },
            shade,
            (if (layers.size == 1) "The line barely shows on this card." else "The top layer barely shows on this card.")
                .takeIf { contrast(layers[0], paper) < SHOWS },
            "The dot barely shows on this card$when_.".takeIf { ways.any { contrast(it.dot, it.paper) < DOT_SHOWS } },
        )
    }

    /** The same with whatever is hard to see put right, and nothing else. */
    fun fixed(wall: Wall? = null): Custom {
        var c = this
        if (c.ways(wall).any { !it.textShows(wall) }) {
            val texts = listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt())
            val works = { d: Custom -> d.ways(wall).all { it.textShows(wall) } }
            // Light text can't suit a pale card by day, nor dark text the night.
            c = texts.map { c.copy(ink = it) }.firstOrNull(works) ?: texts.map { c.copy(ink = it, changes = false) }.maxBy { it.ways(wall).minOf { w -> contrast(w.quiet(wall), wall.behind(w.paper)) } }
        }
        c.fill?.let { shade ->
            if (contrast(c.ink, shade) < READABLE) c = c.copy(fill = (1..20).map { mix(shade, wall.behind(c.paper), it / 20.0) }.first { contrast(c.ink, it) >= READABLE })
        }
        // The wallpaper stays as it is all day, and the shading may have to as well.
        if (wall != null) return if (c.changes && c.problems(wall).isNotEmpty()) copy(changes = false).fixed(wall) else c
        if (contrast(c.layers[0], c.paper) < SHOWS) c = c.copy(layers = listOf(apart(c.layers[0], c.paper)) + c.layers.drop(1))
        // The text shows, so the dot will in its colour.
        if (c.ways(wall).any { contrast(it.dot, it.paper) < DOT_SHOWS }) c = c.copy(dot = c.ink)
        return c
    }

    private fun ThemeColors.quiet(wall: Wall?) = mix(wall.behind(paper), ink, QUIET)
    private fun ThemeColors.textShows(wall: Wall?) = contrast(quiet(wall), wall.behind(paper)) >= READABLE

    fun text(): String = listOfNotNull(
        "card=${hex(paper)}", "text=${hex(ink)}", "dot=${hex(dot)}", "layers=" + layers.joinToString(",", transform = ::hex),
        fill?.let { "shading=${hex(it)}" }, if (changes) "changes=yes" else null,
    ).joinToString(";")

    companion object {
        const val MOST = 7

        private const val SHOWS = 3.0

        /** A dot is solid and stands alone, so it needs less. */
        private const val DOT_SHOWS = 1.5
        private val TIMES = listOf("rise", "set").flatMap { a -> listOf("day", "night").flatMap { b -> (0..20).map { Tone(a, b, it / 20.0) } } }

        /** A theme's colours to start from. Plain has none of its own, so it's
         *  as it is by day. */
        fun of(theme: Theme): Custom {
            val c = theme.colors ?: return Custom(0xFFFFFFFF.toInt(), 0xFF111111.toInt(), 0xFF111111.toInt(), listOf(0xFF111111.toInt()), 0xFFDDDDDD.toInt())
            return Custom(c.paper, c.ink, c.dot, c.stripes.ifEmpty { listOf(c.line) }, c.fill, theme.changes)
        }

        /** Null if it isn't all there. */
        fun from(text: String?): Custom? {
            val said = text.orEmpty().split(";").associate { it.substringBefore("=") to it.substringAfter("=", "") }
            fun color(key: String) = parse(said[key])
            val layers = said["layers"].orEmpty().split(",").map { parse(it) ?: return null }.take(MOST)
            return Custom(color("card") ?: return null, color("text") ?: return null, color("dot") ?: return null, layers, color("shading"), said["changes"] == "yes")
        }

        /** "17595C" or "#17595c" as a colour. */
        fun parse(hex: String?): Int? = hex?.trim()?.removePrefix("#")?.takeIf { h -> h.length == 6 && h.all { it.isLetterOrDigit() } }?.toIntOrNull(16)?.let { it or 0xFF000000.toInt() }

        /** Black or white, whichever reads better on it. */
        fun textFor(color: Int): Int = listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()).maxBy { contrast(it, color) }

        fun hex(color: Int): String = "%06X".format(java.util.Locale.ROOT, color and 0xFFFFFF)
        private fun rgb(color: Int): Long = color.toLong() and 0xFFFFFF
    }
}
