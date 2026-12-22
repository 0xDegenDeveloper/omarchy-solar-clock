package io.github.oxdegendeveloper.solarclock

import android.content.Context
import io.github.oxdegendeveloper.solarclock.core.Place

/**
 * What the widget and the screen remember: the place, which body shows, and
 * which view. `state` steps through the views a tap at a time, since a widget
 * has no right click: 0 view 1, 1 view 1's alternate, 2 view 2.
 */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("solar-clock", Context.MODE_PRIVATE)

    var place: Place?
        get() {
            val lat = prefs.getString("latitude", null)?.toDoubleOrNull() ?: return null
            val lon = prefs.getString("longitude", null)?.toDoubleOrNull() ?: return null
            return Place(
                prefs.getString("name", "") ?: "",
                prefs.getString("detail", "") ?: "",
                lat, lon,
                prefs.getString("zone", "") ?: "",
            )
        }
        set(value) {
            prefs.edit().apply {
                if (value == null) {
                    listOf("name", "detail", "latitude", "longitude", "zone").forEach { remove(it) }
                } else {
                    putString("name", value.name)
                    putString("detail", value.detail)
                    putString("latitude", value.latitude.toString())
                    putString("longitude", value.longitude.toString())
                    putString("zone", value.zone)
                }
            }.apply()
        }

    var view: String
        get() = prefs.getString("view", "sun").takeIf { it == "sun" || it == "moon" } ?: "sun"
        set(value) = prefs.edit().putString("view", value).apply()

    var state: Int
        get() = prefs.getInt("state", 0).coerceIn(0, 2)
        set(value) = prefs.edit().putInt("state", ((value % 3) + 3) % 3).apply()

    val mode: Int get() = if (state == 2) 1 else 0
    val alt: Boolean get() = state == 1

    /** The look. Unknown or missing values fall back to the defaults. */
    var style: Style
        get() {
            val d = Style()
            return Style(
                choice("background", d.background), choice("font", d.font), choice("size", d.size),
                choice("ink", d.ink), choice("shading", d.shading),
                choice("bottomLine", d.bottomLine),
            )
        }
        set(value) = prefs.edit()
            .putString("background", value.background.name)
            .putString("font", value.font.name)
            .putString("size", value.size.name)
            .putString("ink", value.ink.name)
            .putString("shading", value.shading.name)
            .putString("bottomLine", value.bottomLine.name)
            .apply()

    private inline fun <reified T : Enum<T>> choice(key: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == prefs.getString(key, null) } ?: default

    /** Switch body; the view starts over. Tapping the one showing switches
     *  to the other, as the ☀ ☾ icons do in Omarchy and on the Mac. */
    fun pickView(name: String) {
        view = if (name == view) (if (view == "sun") "moon" else "sun") else name
        state = 0
    }
}
