package io.novemberfork.hippiewidgets.core

import java.text.Normalizer
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * The world's towns of about 500 people and up, from GeoNames, searched on
 * the device. The file is sorted by name and searched as it is, without being
 * unpacked; tools/build-towns.py makes it and describes it.
 */
class Towns(private val file: ByteArray) {
    private val townsAt = number(0, '\t').toInt()
    private val namesAt = number(9, '\n').toInt()
    private val zones: List<String>
    private val regions: List<Region>

    init {
        val head = String(file, 0, townsAt, Charsets.UTF_8).split("\n")
        zones = head[1].split("\t")
        regions = head[2].split("\t").map { Region(it.split("|")) }
    }

    private class Region(parts: List<String>) {
        val label = parts.take(2).filter { it.isNotEmpty() }.joinToString(", ")
        private val names = parts.take(2).map { fold(it) }
        private val codes = parts.drop(2).filter { it.isNotEmpty() }.map { fold(it) } + if (parts[3] == "GB") listOf("uk") else emptyList()

        /** "tx", "texas", "tex", "united states", "jersey" for New Jersey. */
        fun matches(words: String) = words in codes || names.any { it.startsWith(words) || " $words" in it }
    }

    /**
     * Towns whose name starts with `query`, bigger ones first, an exact name
     * counting for more. A state or country after the name, with or without a
     * comma, narrows it: "Portland, Maine", "paris tx". Coordinates find
     * that exact spot.
     */
    fun search(query: String): List<Place> {
        parseCoordinates(query)?.let { (lat, lon) -> return listOf(at(lat, lon)) }
        val name = fold(query.substringBefore(","))
        if (name.isEmpty()) return emptyList()
        val where = fold(query.substringAfter(",", ""))
        val found = find(name, where)
        if (found.isNotEmpty() || where.isNotEmpty()) return found
        var space = name.lastIndexOf(' ')
        while (space > 0) {
            find(name.substring(0, space), name.substring(space + 1)).let { if (it.isNotEmpty()) return it }
            space = name.lastIndexOf(' ', space - 1)
        }
        return emptyList()
    }

    private fun find(name: String, where: String): List<Place> {
        // Each town's line, and how well it matches: its best name counts.
        val scores = HashMap<Int, Long>()
        fun add(at: Int, key: String) {
            if (where.isNotEmpty() && !region(at).matches(where)) return
            val score = (population(at) + 1) * (if (key == name) 5 else 1)
            scores[at] = maxOf(score, scores[at] ?: 0)
        }
        starting(name, townsAt, namesAt) { at, key -> add(at, key) }
        starting(name, namesAt, file.size) { at, key -> add(number(field(at, 1), '\n').toInt(), key) }
        return scores.entries.sortedByDescending { it.value }.take(MAX_RESULTS).map { place(it.key) }
    }

    /** An exact spot, called after the nearest town if there is one close by,
     *  and keeping that town's time. */
    fun at(latitude: Double, longitude: Double): Place {
        val (town, km) = nearest(latitude, longitude)
        val near = km < 40
        return Place(
            if (near) town.name else String.format(Locale.ROOT, "%.2f, %.2f", latitude, longitude),
            if (near) town.detail else "", latitude, longitude, town.zone,
        )
    }

    /** The zone for a spot a phone found itself at. The nearest town can be
     *  over a border, so the phone's own zone counts if a town close by keeps
     *  it. If none does, the phone has been somewhere else since. */
    fun zoneAt(latitude: Double, longitude: Double, device: String): String {
        val zone = nearest(latitude, longitude).first.zone
        if (zone == device || zone to device in TWO_TIMES) return device
        val shrink = cos(latitude * PI / 180)
        var at = townsAt
        while (at < namesAt) {
            val lat = field(at, 2)
            val dy = number(lat, '\t') - latitude
            if (Math.abs(dy) < NEARBY) {
                val lon = field(lat, 1)
                val dx = (number(lon, '\t') - longitude) * shrink
                if (dx * dx + dy * dy < NEARBY * NEARBY && zones[number(field(at, 5), '\n').toInt()] == device) return device
            }
            at = next(at)
        }
        return zone
    }

    /** The nearest town, and how far it is in km. */
    fun nearest(latitude: Double, longitude: Double): Pair<Place, Double> {
        val shrink = cos(latitude * PI / 180)
        var best = townsAt
        var least = Double.MAX_VALUE
        var at = townsAt
        while (at < namesAt) {
            val lat = field(at, 2)
            val dy = number(lat, '\t') - latitude
            // Most are ruled out by latitude alone.
            if (dy * dy < least) {
                var dx = Math.abs(number(field(lat, 1), '\t') - longitude)
                if (dx > 180) dx = 360 - dx
                dx *= shrink
                val d = dx * dx + dy * dy
                if (d < least) { least = d; best = at }
            }
            at = next(at)
        }
        return place(best) to sqrt(least) * 111.2
    }

    internal fun all(): Sequence<Place> = generateSequence(townsAt) { next(it).takeIf { n -> n < namesAt } }.map { place(it) }

    internal fun has(name: String): Boolean {
        var found = false
        val key = fold(name)
        starting(key, townsAt, namesAt) { at, _ -> if (text(at) == name) found = true }
        return found
    }

    /** Calls `each` with every line between two offsets whose folded first
     *  field starts with `prefix`, and that field folded. */
    private inline fun starting(prefix: String, from: Int, to: Int, each: (Int, String) -> Unit) {
        val wanted = prefix.toByteArray()
        var lo = from
        var hi = to
        while (lo < hi) {
            val at = lineStart((lo + hi) / 2, from)
            if (compare(fold(text(at)).toByteArray(), wanted) < 0) lo = next(at) else hi = at
        }
        while (lo < to) {
            val key = fold(text(lo))
            if (!key.startsWith(prefix)) break
            each(lo, key)
            lo = next(lo)
        }
    }

    /** By byte, unsigned, as the file is sorted. */
    private fun compare(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val d = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (d != 0) return d
        }
        return a.size - b.size
    }

    private fun place(at: Int): Place {
        val lat = field(at, 2)
        val lon = field(lat, 1)
        val zone = zones[number(field(at, 5), '\n').toInt()]
        return Place(text(at), region(at).label, number(lat, '\t'), number(lon, '\t'), zone)
    }

    private fun population(at: Int): Long = number(field(at, 1), '\t').toLong()
    private fun region(at: Int): Region = regions[number(field(at, 4), '\t').toInt()]

    private fun lineStart(inside: Int, from: Int): Int {
        var at = inside
        while (at > from && file[at - 1] != NEWLINE) at--
        return at
    }

    private fun next(at: Int): Int {
        var end = at
        while (file[end] != NEWLINE) end++
        return end + 1
    }

    /** Where the field `n` tabs on from `at` starts. */
    private fun field(at: Int, n: Int): Int {
        var i = at
        var left = n
        while (left > 0) if (file[i++] == TAB) left--
        return i
    }

    private fun text(at: Int): String = String(file, at, field(at, 1) - 1 - at, Charsets.UTF_8)

    /** Reads "-75.98" in place: going through text is slow a million times. */
    private fun number(at: Int, end: Char): Double {
        var i = at
        val negative = file[i] == '-'.code.toByte()
        if (negative) i++
        var value = 0L
        var scale = 1L
        var decimals = false
        while (file[i] != end.code.toByte()) {
            if (file[i] == '.'.code.toByte()) decimals = true
            else {
                value = value * 10 + (file[i] - '0'.code.toByte())
                if (decimals) scale *= 10
            }
            i++
        }
        return (if (negative) -value else value).toDouble() / scale
    }

    companion object {
        const val MAX_RESULTS = 8

        /** 50 km, in degrees. */
        private const val NEARBY = 0.45

        /** Where people keep a second time the towns don't mention. */
        private val TWO_TIMES = setOf("Asia/Urumqi" to "Asia/Shanghai")
        private const val TAB = '\t'.code.toByte()
        private const val NEWLINE = '\n'.code.toByte()
        private val MARKS = Regex("\\p{Mn}+")
        private val SPACES = Regex("\\s+")
        private val SPELLED = mapOf(
            'ß' to "ss", 'ø' to "o", 'đ' to "d", 'ł' to "l", 'æ' to "ae", 'œ' to "oe", 'ı' to "i", 'ð' to "d", 'þ' to "th",
            '-' to " ", '.' to "", '\'' to "", '’' to "", '‘' to "", '`' to "", 'ʻ' to "", 'ʼ' to "",
        )

        /** For comparing names: small letters, no accents or punctuation.
         *  tools/build-towns.py sorts the file by the same rule. */
        fun fold(name: String): String {
            val plain = if (name.all { it.code < 128 }) name else MARKS.replace(Normalizer.normalize(name, Normalizer.Form.NFKD), "")
            val out = StringBuilder(plain.length)
            for (c in plain.lowercase(Locale.ROOT)) SPELLED[c]?.let { out.append(it) } ?: out.append(c)
            return SPACES.replace(out, " ").trim()
        }
    }
}

private val COORDINATE = Regex("""([+-]?\d+(?:\.\d+)?)\s*°?\s*([NSEWnsew]?)""")

/** Latitude and longitude as maps give them: "36.85, -75.98" or
 *  "36.85° N, 75.98° W". Null if it isn't that. */
fun parseCoordinates(text: String): Pair<Double, Double>? {
    val found = COORDINATE.findAll(text).toList()
    if (found.size != 2 || COORDINATE.replace(text, "").any { it != ',' && !it.isWhitespace() }) return null
    val (lat, lon) = found.map {
        val side = it.groupValues[2].uppercase(Locale.ROOT)
        it.groupValues[1].toDouble() * if (side == "S" || side == "W") -1 else 1
    }
    return if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
}
