package io.novemberfork.hippiewidgets.core

// What a widget says to someone who can't see it. The picture means nothing
// to a screen reader.

/** The place, the view, its next event, and the line under the wave as this
 *  look has it. `message` is what the widget says instead, if it can't draw. */
fun Showing.spoken(snapshot: Snapshot, message: String? = null): String {
    val setting = look.of(sky)
    val parts = if (message != null) listOf(message) else listOf(
        "${sky.label}, ${face.label}",
        snapshot.example,
        if (setting.time) snapshot.time else "",
        if (setting.fact) snapshot.fact else "",
    )
    val place = if (look.place == null) "No place yet" else look.place.name
    return (listOf(place) + parts).filter { it.isNotBlank() }.joinToString(" ") { inWords(it).trimEnd('.') + "." }
}

/** What tapping the wave does. */
val Showing.waveHint: String
    get() = waveTapped().let { if (it == this) "This is the only view." else "Next view, ${it.face.label}." }

/** What tapping one of the ☀ ☾ buttons does. */
fun Showing.skyHint(button: Sky): String {
    val switch = "Switch to ${skyTapped(button).sky.label}"
    return if (button == sky) "${sky.label} is showing. $switch" else switch
}

/** "11h 50m" is read as letters. */
private fun inWords(text: String): String =
    Regex("""(\d+)([hms])\b""").replace(text.replace("% · ", "% lit, ")) {
        val (count, unit) = it.destructured
        val name = when (unit) { "h" -> "hour"; "m" -> "minute"; else -> "second" }
        "$count $name" + if (count == "1") "" else "s"
    }
