package io.novemberfork.hippiewidgets

import android.content.Context
import android.content.SharedPreferences
import io.novemberfork.hippiewidgets.core.Bought
import io.novemberfork.hippiewidgets.core.DayNight
import io.novemberfork.hippiewidgets.core.LookBook
import io.novemberfork.hippiewidgets.core.Settings

private const val DAY_NIGHT = "dayNight"
private const val BOUGHT = "fullVersion"
private const val OWES_THANKS = "owesThanks"

private fun prefs(context: Context): SharedPreferences =
    (context.applicationContext ?: context).getSharedPreferences("hippie-widgets", Context.MODE_PRIVATE)

/** The saved looks and each widget's own state, kept in the app's preferences. */
fun lookBook(context: Context): LookBook {
    val prefs = prefs(context)
    return LookBook(object : Settings {
        // Not getString: earlier versions kept one of these as a number.
        override fun get(key: String): String? = prefs.all[key]?.toString()

        override fun edit(changes: Map<String, String?>) = prefs.edit().apply {
            changes.forEach { (key, value) -> if (value == null) remove(key) else putString(key, value) }
        }.apply()
    })
}

/** The colors chosen for the app's own screens. */
fun dayNight(context: Context) = DayNight.of(prefs(context).getString(DAY_NIGHT, null))

fun keepDayNight(context: Context, choice: DayNight) = prefs(context).edit().putString(DAY_NIGHT, choice.name).apply()

/** Whether the full version is theirs, as Google last said. */
fun fullVersion(context: Context) = Bought.of(prefs(context).getString(BOUGHT, null))

fun keepFullVersion(context: Context, bought: Bought) = prefs(context).edit().putString(BOUGHT, bought.name).apply()

/** Whether Google has yet to be told that a purchase arrived. */
fun owesThanks(context: Context) = prefs(context).getBoolean(OWES_THANKS, false)

fun keepOwedThanks(context: Context, owed: Boolean) = prefs(context).edit().putBoolean(OWES_THANKS, owed).apply()
