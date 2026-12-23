package io.novemberfork.hippiewidgets.core

import java.time.Instant
import kotlin.math.floor

/** A place to compute the sky for. `zone` is an IANA id, or "" for the device's. */
data class Place(
    val name: String,
    val detail: String,
    val latitude: Double,
    val longitude: Double,
    val zone: String,
)

data class Marker(
    val kind: String,
    val clock: String,
    val whenText: String,
    val role: String,
    val fraction: Double,
    /** The lunar cycle's own label (a date), shown whatever the label mode. */
    val text: String?,
    /** "peak" or "trough" for the lunar cycle's markers. */
    val place: String?,
)

data class Section(val day: Boolean, val a: Double, val b: Double, val text: String)

enum class LabelMode { CLOCK, WHEN, SECTIONS }

/** A row of steps, filled as far as `fraction`, and the words over it. With
 *  no steps, only the words. */
data class Steps(val count: Int, val fraction: Double, val big: String, val small: String)

/** Everything one view draws: the wave's heights (121 samples, -1..1), where
 *  now is, the labels, and what the line under the wave can say: the time,
 *  and a fact such as the next noon. `example` is what the view says, in a
 *  few words, for choosing it by. With `steps` there is no wave, and may be
 *  a `bar` under the words.
 *
 *  `outside` puts the labels beyond the wave's crests and troughs, not
 *  between them and the horizon. `least` is how far from the horizon a wave
 *  has to reach to be drawn at full height. */
data class Snapshot(
    val heights: List<Double>,
    val nowFraction: Double?,
    val markers: List<Marker>,
    val sections: List<Section>,
    val labelMode: LabelMode,
    val time: String,
    val fact: String,
    val example: String,
    val outside: Boolean = false,
    val least: Double = 0.0,
    val steps: Steps? = null,
    /** The colours along the wave, and those of now, if they were asked for.
     *  A view without a time of day along it has only now's. */
    val tones: List<Tone> = emptyList(),
    val tone: Tone? = null,
    val bar: Bar? = null,
    /** When the wave begins and ends, if it's one of hours. */
    internal val window: Pair<Double, Double>? = null,
) {
    val hasCurve: Boolean get() = heights.size > 1

    companion object {
        val EMPTY = Snapshot(emptyList(), null, emptyList(), emptyList(), LabelMode.CLOCK, "", "", "")
    }
}

/**
 * What each view shows, from the engine. A port of the Mac app's
 * `ClockModel.recompute`, so the three viewers agree:
 *
 *   sun  TIMES      rise/set times,    "Solar noon tomorrow 11:53 AM"
 *        COUNTDOWN  ago/in,            "Solar noon in 16h 45m"
 *        LENGTH     day/night lengths, "Day 1m 7s shorter than yesterday"
 *   moon TIMES      rise/set times,    "Lunar noon tomorrow 6:13 AM"
 *        COUNTDOWN  ago/in,            "Lunar noon in 11h 5m"
 *        MONTH      the lunar cycle,   "53% · 8 days until new moon"
 *
 * The Mac has no seasons:
 *
 *   seasons YEAR      every day's length, "1m 7s shorter than yesterday"
 *           PROGRESS  how much is gone,   "9 days left"
 *           SEASON    which it is,        "87 days until spring"
 *
 * `scrubbable` keeps the engine's full padding for dragging; the widget can't
 * be dragged, so it asks for only the days it draws, which is much faster.
 */
class Clock(private val engine: Engine, private val scrubbable: Boolean = false) {
    // Good for the hour they were computed in. The moon's rises and sets are
    // kept per place, since each widget can show a different one.
    private var cachedHour = Double.NaN
    private val cachedMoonEvents = mutableMapOf<String, Any?>()
    private var cachedPhases: Any? = null
    // And the length of each of a year's days, which is good all day.
    private val cachedYears = mutableMapOf<String, Any?>()

    /** How often the moon's events were computed, for the tests. */
    internal var moonEventRuns = 0
        private set

    fun offsetSeconds(zone: String, nowMs: Double): Double =
        zoneOf(zone).rules.getOffset(Instant.ofEpochMilli(nowMs.toLong())).totalSeconds.toDouble()

    /** The same for any instant around now, as a function of the engine's, so
     *  that tomorrow's times are right when the clocks change tonight. */
    private fun offsets(zone: String, nowMs: Double): Any? = engine.call("offsetSchedule", *zoneOf(zone).offsetsAround(nowMs))

    /** The bar's hover text, e.g. "Sunset @ 4:48 PM, 1h 02m". */
    fun tooltip(place: Place, nowMs: Double): String {
        engine.call("setHours24", false)
        val report = report(place, nowMs) ?: return ""
        val event = engine.call("upcomingSunEvent", report, nowMs) ?: return ""
        return engine.string("tooltip", event, nowMs)
    }

    private fun report(place: Place, nowMs: Double): Any? =
        engine.call("localReport", place.latitude, place.longitude, nowMs, offsets(place.zone, nowMs))

    /** `shift` is the drag, in chart widths. `hours24` writes 19:08, not
     *  7:08 PM. `tones` adds the colours, for a look that uses them. */
    fun snapshot(
        place: Place?, sky: Sky, face: Face, nowMs: Double, shift: Double = 0.0, hours24: Boolean = false, tones: Boolean = false,
    ): Snapshot {
        if (place == null) return Snapshot.EMPTY
        val drawn = uncoloured(place, sky, face, nowMs, shift, hours24)
        if (!tones) return drawn
        val along = when {
            face == Face.YEAR -> yearTones(place.latitude)
            drawn.window == null -> emptyList()
            // The moon's wave is up at night, and has its colours then.
            sky == Sky.MOON -> heightTones(drawn.heights)
            else -> drawn.window.let { (from, to) -> engine.call("skyTones", place.latitude, place.longitude, from, to, FADE_STEPS).items().map(::tone) }
        }
        return drawn.copy(tones = along, tone = tone(engine.call("skyTone", place.latitude, place.longitude, nowMs)))
    }

    private fun tone(t: Any?) = Tone(t.str("from").orEmpty(), t.str("to").orEmpty(), t.num("t") ?: 0.0)

    private fun uncoloured(place: Place, sky: Sky, face: Face, nowMs: Double, shift: Double, hours24: Boolean): Snapshot {
        engine.call("setHours24", hours24)
        val lat = place.latitude
        val lon = place.longitude
        val offset = offsetSeconds(place.zone, nowMs)
        val offsets = offsets(place.zone, nowMs)
        val alt = face == Face.COUNTDOWN
        val time = engine.string("clockFromMs", nowMs, offset) + " now"
        /** The engine writes "7:08 PM now · Solar noon ..." as one line. */
        fun noonFact(name: String, at: Double?) =
            engine.string("nowLine", name, at, nowMs, offsets, alt).substringAfter(" · ", "")
        if (face == Face.PROGRESS) return progress(lat, engine.call("yearSoFar", nowMs, offset), time)
        if (face == Face.SEASON) return season(lat, nowMs, offset, time)
        if (face == Face.YEAR) return year(lat, lon, nowMs, offset)
        val report = engine.call("localReport", lat, lon, nowMs, offsets) ?: return Snapshot.EMPTY

        val resting = engine.call("chartWindow", report, nowMs, 0.0)
        val span = (resting.num("windowEnd") ?: 0.0) - (resting.num("windowStart") ?: 0.0)
        val sunCurve = engine.call("daylightCurve", report, nowMs, shift * span)
        val noon = engine.call("nextNoon", lat, lon, nowMs, offsets)
        val hour = floor(nowMs / 3_600_000) * 3_600_000
        if (hour != cachedHour) {
            cachedHour = hour
            cachedMoonEvents.clear()
            cachedPhases = null
        }

        if (face == Face.MONTH) {
            val pad = if (scrubbable) engine.phasePadMs else 40 * 86_400_000.0
            val phases = cachedPhases ?: engine.call("principalPhases", hour - pad, hour + pad).also { cachedPhases = it }
            val dateFn = engine.call("makeDate", offsets)
            val curve = engine.call("cycleCurve", nowMs, shift * engine.synodicMs, phases, dateFn)
            val illumination = engine.call("phase", nowMs).num("illumination") ?: 0.0
            val fact = engine.string("cycleLine", illumination, phases, nowMs)
            return picture(curve, face, sampled = true, labelMode = LabelMode.CLOCK, time = time, fact = fact)
        }

        if (sky == Sky.MOON) {
            // Without a drag, the window ends within 29 hours of now.
            val pad = if (scrubbable) engine.eventPadMs else 36 * 3_600_000.0
            val events = cachedMoonEvents.getOrPut("$lat|$lon") {
                moonEventRuns++
                engine.call("moonEvents", lat, lon, hour - pad, hour + pad)
            }
            // The sun's window, or one like it while the sun has none.
            val window = engine.call("chartWindow", report, nowMs, shift * span)
            val start = window.num("windowStart") ?: 0.0
            val end = window.num("windowEnd") ?: 0.0
            val clock = engine.call("makeClock", offsets)
            val whenFn = engine.call("makeWhen", nowMs)
            val curve = engine.call("moonCurve", lat, lon, events, start, end, nowMs, clock, whenFn)
            val transit = engine.number("nextTransit", floor(nowMs / 60_000) * 60_000, lat, lon)
            return picture(curve, face, sampled = true, if (alt) LabelMode.WHEN else LabelMode.CLOCK, time, noonFact("Lunar", transit))
        }

        if (sunCurve == null) return noWave(report, engine.call("sunIsUp", lat, lon, nowMs) == true, nowMs, offsets, time)
        if (face == Face.LENGTH) return picture(sunCurve, face, sampled = false, LabelMode.SECTIONS, time, engine.string("changeLine", noon))
        val label = if (alt) LabelMode.WHEN else LabelMode.CLOCK
        return picture(sunCurve, face, sampled = false, label, time, noonFact("Solar", noon.num("noonMs")))
    }

    /** Far enough north or south, the sun can skip a day, or stay for it. The
     *  days either side have no wave either, but do have a sunrise or sunset. */
    private fun noWave(report: Any?, up: Boolean, nowMs: Double, offsets: Any?, time: String): Snapshot {
        fun day(ms: Double) = floor((ms + (engine.number("offsetAt", offsets, ms) ?: 0.0) * 1000) / 86_400_000)
        val today = engine.call("sunTimeline", report).items().filter { day(it.num("at") ?: 0.0) == day(nowMs) }
        val event = today.firstOrNull { (it.num("at") ?: 0.0) > nowMs } ?: today.lastOrNull()
        val steps = if (event != null) {
            val at = event.num("at") ?: 0.0
            val name = event.str("kind").orEmpty().replaceFirstChar { it.uppercase() }
            val away = engine.string("relativeWhen", at - nowMs, at > nowMs)
            Steps(0, 0.0, "$name ${engine.string("clockFromMs", at, offsets)}", away.replaceFirstChar { it.uppercase() })
        } else if (up) Steps(0, 0.0, "Sun up all day", "And all night.") else Steps(0, 0.0, "No sunrise today", "It'll be back.")
        return Snapshot(emptyList(), null, emptyList(), emptyList(), LabelMode.CLOCK, time, "", steps.big, steps = steps)
    }

    private fun yearTones(lat: Double) = engine.call("yearTones", lat, FADE_STEPS).items().map(::tone)

    private fun progress(lat: Double, year: Any?, time: String): Snapshot {
        val done = year.str("done").orEmpty()
        val fraction = year.num("fraction") ?: 0.0
        val steps = Steps(12, fraction, done, "${year.num("year")?.toInt()}, that is")
        return Snapshot(emptyList(), null, emptyList(), emptyList(), LabelMode.CLOCK, time, year.str("left").orEmpty(), done, steps = steps, bar = Bar(fraction, yearTones(lat)))
    }

    private fun season(lat: Double, nowMs: Double, offset: Double, time: String): Snapshot {
        val now = engine.call("seasonNow", lat, nowMs, offset)
        val steps = Steps(0, 0.0, now.str("name").orEmpty(), "Day ${now.num("day")?.toInt()} of ${now.num("days")?.toInt()}")
        val bar = Bar(
            engine.call("yearSoFar", nowMs, offset).num("fraction") ?: 0.0,
            yearTones(lat),
        )
        val example = "${steps.big}, ${steps.small.replaceFirstChar { it.lowercase() }}"
        return Snapshot(emptyList(), null, emptyList(), emptyList(), LabelMode.CLOCK, time, now.str("line").orEmpty(), example, steps = steps, bar = bar)
    }

    private fun year(lat: Double, lon: Double, nowMs: Double, offset: Double): Snapshot {
        val today = floor((nowMs + offset * 1000) / 86_400_000).toLong()
        val key = "$lat|$lon|$offset|$today"
        val light = cachedYears[key] ?: engine.call("daylightYear", lat, lon, nowMs, offset).also {
            cachedYears.keys.removeAll { old -> !old.endsWith("|$today") }
            cachedYears[key] = it
        }
        val curve = engine.call("yearCurve", light, nowMs, offset, engine.call("makeDate", offset))
        return picture(
            curve, Face.YEAR, sampled = true, LabelMode.CLOCK,
            time = engine.string("daylightLine", light), fact = engine.string("daylightChange", light),
        ).copy(outside = true, least = YEAR_LEAST)
    }

    private fun picture(curve: Any?, face: Face, sampled: Boolean, labelMode: LabelMode, time: String, fact: String): Snapshot {
        if (curve == null) return Snapshot(emptyList(), null, emptyList(), emptyList(), labelMode, time, fact, "")
        val fn = if (sampled) "sampledHeight" else "solarHeight"
        val heights = (0..STEPS).map { step ->
            val h = engine.number(fn, curve, step.toDouble() / STEPS) ?: 0.0
            if (h.isFinite()) h else 0.0
        }
        val now = curve.num("nowFraction")?.takeIf { it in 0.0..1.0 }
        val markers = curve.field("markers").items().map {
            Marker(
                kind = it.str("kind") ?: "",
                clock = it.str("clock") ?: "",
                whenText = it.str("when") ?: "",
                role = it.str("role") ?: "context",
                fraction = it.num("fraction") ?: 0.0,
                text = it.str("text"),
                place = it.str("place"),
            )
        }
        val spans = if (labelMode == LabelMode.SECTIONS) engine.call("sections", curve).items().map {
            Section(it.bool("day"), it.num("a") ?: 0.0, it.num("b") ?: 0.0, it.str("text") ?: "")
        } else emptyList()
        val next = markers.firstOrNull { it.role == "next" }
        val name = next?.kind.orEmpty().replaceFirstChar { it.uppercase() }
        val example = when (face) {
            Face.TIMES -> next?.let { "$name ${it.clock}" }
            Face.COUNTDOWN -> next?.let { "$name ${it.whenText}" }
            Face.LENGTH -> spans.firstOrNull { it.day }?.let { "Daylight ${it.text}" }
            Face.MONTH -> markers.firstOrNull { it.text != null && it.fraction > (now ?: 0.0) }
                ?.let { (if (it.place == "peak") "Full moon " else "New moon ") + it.text }
            Face.YEAR -> (markers.firstOrNull { it.fraction > (now ?: 0.0) } ?: markers.firstOrNull())
                ?.let { (when (it.kind) { "longest" -> "Longest day "; "shortest" -> "Shortest day "; else -> "" }) + it.text }
            Face.PROGRESS, Face.SEASON -> null
        }
        // The sun's and the moon's waves are of hours. A month's and a year's aren't.
        val window = if (face == Face.MONTH || face == Face.YEAR) null else curve.num("windowStart")?.let { from -> curve.num("windowEnd")?.let { from to it } }
        return Snapshot(heights, now, markers, spans, labelMode, time, fact, example.orEmpty(), window = window)
    }

    companion object {
        const val STEPS = 120

        /** Days two hours off 12, as they get 30 degrees from the equator.
         *  Nearer to it the year is flat, and should look it. */
        const val YEAR_LEAST = 1 / 6.0
    }
}
