package io.novemberfork.hippiewidgets.core

/** One view of a sky. `about` describes it until there is a place to give a
 *  real example from. */
enum class Face(val label: String, val about: String) {
    TIMES("Times", "When it rises and sets"),
    COUNTDOWN("Countdown", "How long until it does"),
    LENGTH("Day length", "How long the day and night are"),
    MONTH("Whole month", "From new moon to full and back"),
    YEAR("Year of daylight", "The same wave, one year long"),
    PROGRESS("Year so far", "How much of it is gone"),
    SEASON("Time of year", "Which season, and how far into it"),
}

/** Something a widget can show, and its views in their usual order. Stored
 *  by enum name. */
enum class Sky(val label: String, val faces: List<Face>) {
    SUN("Sun", listOf(Face.TIMES, Face.COUNTDOWN, Face.LENGTH)),
    MOON("Moon", listOf(Face.TIMES, Face.COUNTDOWN, Face.MONTH)),
    SEASONS("Seasons", listOf(Face.YEAR, Face.PROGRESS, Face.SEASON));

    companion object {
        /** Older versions wrote "sun" and "moon". */
        fun of(text: String?): Sky? = entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
    }
}

data class FaceSetting(val face: Face, val on: Boolean = true)

/** A theme and a dot for one sky, apart from the rest of its look. Kept while
 *  it isn't `on`, for coming back to. */
data class Own(val theme: Theme, val dot: Dot, val on: Boolean = true, val palette: Palette? = null)

/** What a look does with one sky: whether it shows it, which views in which
 *  order, and whether the line under the wave has the time and the fact. */
data class SkySetting(
    val sky: Sky,
    val on: Boolean = true,
    val faces: List<FaceSetting> = sky.faces.map { FaceSetting(it) },
    val time: Boolean = true,
    val fact: Boolean = true,
    val own: Own? = null,
) {
    val showing: List<Face> get() = faces.filter { it.on }.map { it.face }
}

/** What every look showed before there was more to choose from. */
private val FIRST_SKIES = listOf(Sky.SUN, Sky.MOON)

/** What a new look shows: the sun and the moon, with the rest there to turn
 *  on. Skies added later start off in looks already made too (`skiesFrom`
 *  sees to that), so an update changes nobody's widget. */
fun startingSkies(): List<SkySetting> = Sky.entries.map { SkySetting(it, on = it in FIRST_SKIES) }

/** "MOON+ MONTH+ TIMES- time+ fact-;SUN-": in order, + for on and - for off. */
fun List<SkySetting>.asText(): String = joinToString(";") { s ->
    fun mark(name: String, on: Boolean) = name + if (on) "+" else "-"
    (listOf(mark(s.sky.name, s.on)) + s.faces.map { mark(it.face.name, it.on) } + mark("time", s.time) + mark("fact", s.fact) +
        s.own?.let { listOf(mark("own", it.on), mark("theme=${it.theme.name}", true), mark("dot=${it.dot.name}", true)) + listOfNotNull(it.palette?.let { p -> mark("palette=${p.id}", true) }) }.orEmpty()).joinToString(" ")
}

/** Reads `asText` back. What it doesn't mention is added at the end, off;
 *  what it doesn't know is skipped. Null if there is nothing to go on. */
fun skiesFrom(text: String, palettes: (Int?) -> Palette? = { null }): List<SkySetting>? {
    val read = text.split(";").mapNotNull { part ->
        val marks = part.trim().split(" ").filter { it.length > 1 }.map { it.dropLast(1) to it.endsWith("+") }
        val sky = marks.firstOrNull()?.let { (name, _) -> Sky.entries.firstOrNull { it.name == name } } ?: return@mapNotNull null
        val rest = marks.drop(1)
        val known = rest.mapNotNull { (name, on) -> sky.faces.firstOrNull { it.name == name }?.let { FaceSetting(it, on) } }.distinctBy { it.face }
        val faces = known + (sky.faces - known.map { it.face }.toSet()).map { FaceSetting(it, on = false) }
        fun said(name: String) = rest.firstOrNull { it.first == name }?.second ?: true
        fun named(what: String) = rest.firstOrNull { it.first.startsWith("$what=") }?.first?.substringAfter("=")
        val theme = Theme.entries.firstOrNull { it.name == named("theme") }
        val palette = if (theme == Theme.CUSTOM) palettes(named("palette")?.toIntOrNull()) else null
        SkySetting(
            sky, marks.first().second,
            if (faces.any { it.on }) faces else faces.map { it.copy(on = true) },
            said("time"), said("fact"),
            theme?.let { Own(if (it == Theme.CUSTOM && palette == null) Theme.PLAIN else it, Dot.of(named("dot")) ?: Dot.PLAIN, said("own"), palette) },
        )
    }.distinctBy { it.sky }
    if (read.isEmpty()) return null
    val all = read + (Sky.entries - read.map { it.sky }.toSet()).map { SkySetting(it, on = false) }
    return if (all.any { it.on }) all else all.mapIndexed { i, s -> if (i == 0) s.copy(on = true) else s }
}

/** What a look from before there were settings for each sky showed: both, all
 *  views, opening on `view` ("sun" or "moon") at `state` 0 to 2. */
internal fun olderSkies(view: String?, state: Int, line: Boolean): List<SkySetting> {
    val first = Sky.of(view)?.takeIf { it in FIRST_SKIES } ?: Sky.SUN
    return (listOf(first) + (Sky.entries - first)).map { sky ->
        // Turned round to start there, so tapping still goes the same way.
        val from = if (sky == first) state else 0
        SkySetting(sky, sky in FIRST_SKIES, (sky.faces.drop(from) + sky.faces.take(from)).map { FaceSetting(it) }, time = line, fact = line)
    }
}
