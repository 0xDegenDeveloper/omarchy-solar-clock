package io.novemberfork.hippiewidgets.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** How many parts a wave or a bar is divided into, to colour it by. */
const val FADE_STEPS = 60

/** Between two of the skies or seasons below, or "day", which is the theme's
 *  own colours. From engine/Tones.js. */
data class Tone(val from: String, val to: String, val amount: Double)

/** A bar coloured by `tones`, with a mark at `fraction`. */
data class Bar(val fraction: Double, val tones: List<Tone>)

/** What the card and the wave's layers are at night, and at sunrise and
 *  sunset, which are two themes of their own. And each season's layers. */
private val NIGHT = ThemeColors(0x0B1230, 0xFFFFFF, stripes = listOf(0xD5DCFF, 0xA9B5F0, 0x7F8BDC, 0x5F69C0))
private val SEASONS = mapOf(
    "winter" to listOf(0xDCEBFF, 0x9DC3F5, 0x6390DA, 0x3F5FA8),
    "spring" to listOf(0xE9F5A8, 0xA8D86A, 0x5DB565, 0xF08FB8),
    "summer" to listOf(0xFFF0A0, 0xFFD24A, 0xFFA83A, 0xF0783A),
    "fall" to listOf(0xFFD071, 0xF0923A, 0xD4562E, 0x8E3B3B),
).mapValues { (_, layers) -> layers.map { it or BLACK } }

private fun skyOf(name: String): ThemeColors? = when (name) {
    "rise" -> Theme.SUNRISE.colors
    "set" -> Theme.SUNSET.colors
    "night" -> NIGHT
    else -> null
}

/** The wave's layers at a moment, the first along its top edge; one, for a
 *  theme with a line. The first is kept apart from `behind`, what it's on. */
fun ThemeColors.layersAt(tone: Tone, behind: Int): List<Int> {
    // A line in the text's colour has none of its own to show by day.
    val own = stripes.ifEmpty { listOf(if (line == ink) GOLD else line) }
    fun layers(name: String) = (SEASONS[name] ?: skyOf(name)?.stripes)?.let { spread(it, own.size) } ?: own
    val mixed = layers(tone.from).zip(layers(tone.to)) { a, b -> mix(a, b, tone.amount) }
    return listOf(apart(mixed.first(), behind)) + mixed.drop(1)
}

/** The colours for a wave by its own heights: the theme's while it's above the
 *  horizon, the night's while it's below. As engine/Tones.js has it for the sun. */
internal fun heightTones(heights: List<Double>): List<Tone> {
    if (heights.size < 2) return emptyList()
    val top = heights.max()
    val bottom = heights.min()
    val n = heights.size - 1
    return (0..FADE_STEPS).map { step ->
        val i = step * n / FADE_STEPS
        val h = heights[i]
        val from = if (heights[min(n, i + 1)] > heights[max(0, i - 1)]) "rise" else "set"
        val way = if (h > 0) h / top else if (bottom < 0) h / bottom else 0.0
        val x = ((way - 0.25) / 0.72).coerceIn(0.0, 1.0)
        Tone(from, if (h > 0) "day" else "night", x * x * (3 - 2 * x))
    }
}

/** The whole theme at a moment, card and all. Its text turns light or dark if
 *  the card then calls for it, unless there's no `card` to be seen. */
fun ThemeColors.at(tone: Tone, card: Boolean = true): ThemeColors {
    fun paper(name: String) = skyOf(name)?.paper ?: paper
    val now = mix(paper(tone.from), paper(tone.to), tone.amount)
    fun hex(c: Int) = c.toLong() and 0xFFFFFF
    val layers = layersAt(tone, now)
    fun reads(c: Int) = contrast(mix(now, c, QUIET), now) >= READABLE
    val text = if (!card || reads(ink)) ink else listOf(paper, WHITE, BLACK).firstOrNull(::reads) ?: listOf(WHITE, BLACK).maxBy { contrast(it, now) }
    val mark = if (dot == ink || contrast(dot, now) < 1.5) text else dot
    if (stripes.isNotEmpty()) return ThemeColors(hex(now), hex(text), dot = hex(mark), stripes = layers.map(::hex))
    val away = if (contrast(text, WHITE) < contrast(text, BLACK)) BLACK else WHITE
    // Shading is the theme's own by day, and away from the text's colour otherwise.
    fun shade(name: String) = if (skyOf(name) == null) fill ?: paper(name) else mix(paper(name), away, 0.3)
    val shading = fill?.let { mix(shade(tone.from), shade(tone.to), tone.amount) }
        ?.let { s -> (0..20).map { mix(s, away, it / 20.0) }.first { contrast(text, it) >= READABLE } }
    return ThemeColors(hex(now), hex(text), hex(layers.first()), shading?.let(::hex), hex(mark))
}

/** The one colour a season or a stretch between two has on a bar. */
fun Tone.season(): Int = mix(SEASONS.getValue(from)[1], SEASONS.getValue(to)[1], amount)

/** A palette over some other number of layers, end to end. */
private fun spread(palette: List<Int>, count: Int): List<Int> = List(count) { i ->
    val at = if (count < 2) 0.0 else i.toDouble() / (count - 1) * (palette.size - 1)
    val from = min(at.toInt(), palette.size - 2)
    mix(palette[from], palette[from + 1], at - from)
}

/** `color`, taken towards black or white until it shows on `behind`. */
internal fun apart(color: Int, behind: Int): Int {
    val end = if (contrast(WHITE, behind) > contrast(BLACK, behind)) WHITE else BLACK
    return (0..20).map { mix(color, end, it / 20.0) }.firstOrNull { contrast(it, behind) >= 3 } ?: end
}

/** Every card has black or white text at least this clear, even drawn a little
 *  faint; the middle greys have no better. */
internal const val READABLE = 3.5
private const val GOLD = 0xFFFFC83D.toInt()
private const val WHITE = -1
private const val BLACK = 0xFF000000.toInt()

internal fun mix(a: Int, b: Int, amount: Double): Int {
    fun part(shift: Int): Int {
        val x = a shr shift and 255
        return (x + ((b shr shift and 255) - x) * amount).roundToInt() shl shift
    }
    return BLACK or part(16) or part(8) or part(0)
}

/** WCAG contrast. */
internal fun contrast(a: Int, b: Int): Double {
    val (x, y) = light(a) to light(b)
    return (max(x, y) + 0.05) / (min(x, y) + 0.05)
}

private fun light(c: Int): Double {
    fun part(shift: Int) = ((c shr shift and 255) / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
}
