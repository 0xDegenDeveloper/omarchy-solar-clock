package io.novemberfork.hippiewidgets.core

/** Which colors the app's own screens wear. The widgets have their looks and
 *  take no notice. `night` is null when the device decides. */
enum class DayNight(override val label: String, val night: Boolean?) : Choice {
    DAY("Day", false), NIGHT("Night", true), MATCH("Match device", null);

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: MATCH
    }
}
