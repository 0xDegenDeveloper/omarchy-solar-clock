package io.novemberfork.hippiewidgets.core

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Names newer than some phones, each with an older one that keeps the same
 *  time today. */
private val OLDER_NAMES = mapOf(
    "Europe/Kyiv" to "Europe/Kiev",
    "America/Nuuk" to "America/Godthab",
    "America/Ciudad_Juarez" to "America/Denver",
    "America/Coyhaique" to "America/Punta_Arenas",
    "Asia/Qostanay" to "Asia/Aqtobe",
    "Pacific/Kanton" to "Pacific/Enderbury",
)

/** The zone by its IANA id; the device's for "", or for one nobody knows. */
fun zoneOf(id: String, find: (String) -> ZoneId = ZoneId::of): ZoneId =
    listOfNotNull(id, OLDER_NAMES[id]).firstNotNullOfOrNull { runCatching { find(it) }.getOrNull() } ?: ZoneId.systemDefault()

/** The offsets from UTC around an instant, as the engine's `offsetSchedule`
 *  takes them: the first, then when each change comes and what it is after. */
internal fun ZoneId.offsetsAround(nowMs: Double): Array<Any?> {
    // As far as the moon's phases can be dragged.
    val reach = Duration.ofDays(200)
    var at = Instant.ofEpochMilli(nowMs.toLong()) - reach
    val end = at + reach + reach
    val told = mutableListOf<Any?>(rules.getOffset(at).totalSeconds.toDouble())
    while (true) {
        val change = rules.nextTransition(at)?.takeIf { it.instant <= end } ?: break
        at = change.instant
        told += at.toEpochMilli().toDouble()
        told += change.offsetAfter.totalSeconds.toDouble()
    }
    return told.toTypedArray()
}
