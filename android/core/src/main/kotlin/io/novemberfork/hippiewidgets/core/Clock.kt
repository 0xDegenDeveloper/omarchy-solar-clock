package io.novemberfork.hippiewidgets.core

import java.time.Instant
import java.time.ZoneId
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

/** Everything one view draws: the wave's heights (121 samples, -1..1), where
 *  now is, the labels, and the line under the wave. */
data class Snapshot(
    val heights: List<Double>,
    val nowFraction: Double?,
    val markers: List<Marker>,
    val sections: List<Section>,
    val labelMode: LabelMode,
    val line: String,
) {
    val hasCurve: Boolean get() = heights.size > 1

    companion object {
        val EMPTY = Snapshot(emptyList(), null, emptyList(), emptyList(), LabelMode.CLOCK, "")
    }
}

/**
 * What each view shows, from the engine. A port of the Mac app's
 * `ClockModel.recompute`, so the three viewers agree:
 *
 *   sun  view 1: rise/set times,   "7:08 PM now · Solar noon tomorrow 11:53 AM"
 *          alt:  ago/in,           "7:08 PM now · Solar noon in 16h 45m"
 *        view 2: day/night lengths, "Day 1m 7s shorter than yesterday"
 *   moon view 1: rise/set times,   "7:08 PM now · Lunar noon tomorrow 6:13 AM"
 *          alt:  ago/in,           "7:08 PM now · Lunar noon in 11h 5m"
 *        view 2: the lunar cycle,  "53% · 8 days until new moon"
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

    /** How often the moon's events were computed, for the tests. */
    internal var moonEventRuns = 0
        private set

    fun offsetSeconds(zone: String, nowMs: Double): Double {
        val id = runCatching { if (zone.isBlank()) ZoneId.systemDefault() else ZoneId.of(zone) }
            .getOrDefault(ZoneId.systemDefault())
        return id.rules.getOffset(Instant.ofEpochMilli(nowMs.toLong())).totalSeconds.toDouble()
    }

    /** The bar's hover text, e.g. "Sunset @ 4:48 PM, 1h 02m". */
    fun tooltip(place: Place, nowMs: Double): String {
        val report = report(place, nowMs) ?: return ""
        val event = engine.call("upcomingSunEvent", report, nowMs) ?: return ""
        return engine.string("tooltip", event, nowMs)
    }

    private fun report(place: Place, nowMs: Double): Any? =
        engine.call("localReport", place.latitude, place.longitude, nowMs, offsetSeconds(place.zone, nowMs))

    /** `view` is "sun" or "moon"; `mode` 0 or 1; `alt` the first view's
     *  alternate; `shift` the drag, in chart widths. */
    fun snapshot(place: Place?, view: String, mode: Int, alt: Boolean, nowMs: Double, shift: Double = 0.0): Snapshot {
        if (place == null) return Snapshot.EMPTY
        val lat = place.latitude
        val lon = place.longitude
        val offset = offsetSeconds(place.zone, nowMs)
        val report = engine.call("localReport", lat, lon, nowMs, offset) ?: return Snapshot.EMPTY

        val resting = engine.call("daylightCurve", report, nowMs, 0.0)
        val span = (resting.num("windowEnd") ?: 0.0) - (resting.num("windowStart") ?: 0.0)
        val sunCurve = engine.call("daylightCurve", report, nowMs, shift * span)
        val noon = engine.call("nextNoon", lat, lon, nowMs, offset)
        val hour = floor(nowMs / 3_600_000) * 3_600_000
        if (hour != cachedHour) {
            cachedHour = hour
            cachedMoonEvents.clear()
            cachedPhases = null
        }

        if (view == "moon" && mode == 1) {
            val pad = if (scrubbable) engine.phasePadMs else 40 * 86_400_000.0
            val phases = cachedPhases ?: engine.call("principalPhases", hour - pad, hour + pad).also { cachedPhases = it }
            val dateFn = engine.call("makeDate", offset)
            val curve = engine.call("cycleCurve", nowMs, shift * engine.synodicMs, phases, dateFn)
            val illumination = engine.call("phase", nowMs).num("illumination") ?: 0.0
            val line = engine.string("cycleLine", illumination, phases, nowMs)
            return picture(curve, sampled = true, labelMode = LabelMode.CLOCK, line = line, sections = false)
        }

        if (view == "moon") {
            // Without a drag, the window ends within 29 hours of now.
            val pad = if (scrubbable) engine.eventPadMs else 36 * 3_600_000.0
            val events = cachedMoonEvents.getOrPut("$lat|$lon") {
                moonEventRuns++
                engine.call("moonEvents", lat, lon, hour - pad, hour + pad)
            }
            val start = sunCurve.num("windowStart") ?: 0.0
            val end = sunCurve.num("windowEnd") ?: 0.0
            val clock = engine.call("makeClock", offset)
            val whenFn = engine.call("makeWhen", nowMs)
            val curve = engine.call("moonCurve", lat, lon, events, start, end, nowMs, clock, whenFn)
            val transit = engine.number("nextTransit", floor(nowMs / 60_000) * 60_000, lat, lon)
            val line = engine.string("nowLine", "Lunar", transit, nowMs, offset, alt)
            return picture(curve, sampled = true, labelMode = if (alt) LabelMode.WHEN else LabelMode.CLOCK, line = line, sections = false)
        }

        val noonAt = noon.num("noonMs")
        val line = if (mode == 1) engine.string("changeLine", noon)
        else engine.string("nowLine", "Solar", noonAt, nowMs, offset, alt)
        val label = if (mode == 1) LabelMode.SECTIONS else if (alt) LabelMode.WHEN else LabelMode.CLOCK
        return picture(sunCurve, sampled = false, labelMode = label, line = line, sections = mode == 1)
    }

    private fun picture(curve: Any?, sampled: Boolean, labelMode: LabelMode, line: String, sections: Boolean): Snapshot {
        if (curve == null) return Snapshot(emptyList(), null, emptyList(), emptyList(), labelMode, line)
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
        val spans = if (sections) engine.call("sections", curve).items().map {
            Section(it.bool("day"), it.num("a") ?: 0.0, it.num("b") ?: 0.0, it.str("text") ?: "")
        } else emptyList()
        return Snapshot(heights, now, markers, spans, labelMode, line)
    }

    /** Offline matches from the engine's city list (Omarchy Elsewhen's). */
    fun searchCities(query: String): List<Place> = places(engine.call("searchCities", engine.cities, query))

    /** The Open-Meteo geocoder URL for an online search, or "" for too short. */
    fun geocodeUrl(query: String): String = engine.string("geocodeUrl", query)

    /** Offline matches, then the geocoder's that aren't the same place. */
    fun merge(offline: String, rawGeocode: String): List<Place> {
        val local = engine.call("searchCities", engine.cities, offline)
        val online = engine.call("parseGeocode", rawGeocode)
        return places(engine.call("merge", local, online))
    }

    private fun places(value: Any?): List<Place> = value.items().mapNotNull {
        val lat = it.num("latitude") ?: return@mapNotNull null
        val lon = it.num("longitude") ?: return@mapNotNull null
        Place(it.str("name") ?: "", it.str("description") ?: "", lat, lon, it.str("zone") ?: "")
    }

    companion object {
        const val STEPS = 120
    }
}
