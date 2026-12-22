package io.github.oxdegendeveloper.solarclock

import android.content.Context
import io.github.oxdegendeveloper.solarclock.core.LookBook
import io.github.oxdegendeveloper.solarclock.core.Settings

/** The saved looks and each widget's own state, kept in the app's preferences. */
fun lookBook(context: Context): LookBook {
    val prefs = context.applicationContext.getSharedPreferences("solar-clock", Context.MODE_PRIVATE)
    return LookBook(object : Settings {
        // Not getString: earlier versions kept one of these as a number.
        override fun get(key: String): String? = prefs.all[key]?.toString()

        override fun edit(changes: Map<String, String?>) = prefs.edit().apply {
            changes.forEach { (key, value) -> if (value == null) remove(key) else putString(key, value) }
        }.apply()
    })
}
