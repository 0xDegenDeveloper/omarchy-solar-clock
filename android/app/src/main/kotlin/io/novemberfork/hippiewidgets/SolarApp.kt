package io.novemberfork.hippiewidgets

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import io.novemberfork.hippiewidgets.core.Clock
import io.novemberfork.hippiewidgets.core.Engine
import io.novemberfork.hippiewidgets.core.Towns
import java.lang.ref.SoftReference
import java.util.TimeZone

/** Holds the engine: loading it takes a moment, so it is loaded once per
 *  process and shared by the widget and the screen. */
class SolarApp : Application() {
    /** Dark mode or the phone's colours may have changed; the widgets are
     *  pictures, so they have to be drawn again. If the app isn't running,
     *  they catch up at the next 15-minute redraw. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        SolarWidget.refreshAll(this)
    }

    companion object {
        private val lock = Any()
        @Volatile private var engine: Engine? = null

        fun engine(context: Context): Engine {
            engine?.let { return it }
            synchronized(lock) {
                engine?.let { return it }
                val assets = context.applicationContext.assets
                val loaded = Engine { name -> assets.open("engine/$name").bufferedReader().use { it.readText() } }
                engine = loaded
                return loaded
            }
        }

        /** Runs `block` with a Clock, one caller at a time: the Clock caches
         *  the moon's events, and Rhino shares one scope. */
        fun <T> withClock(context: Context, scrubbable: Boolean = false, block: (Clock) -> T): T {
            val e = engine(context)
            synchronized(lock) {
                val clock = if (scrubbable) screenClock ?: Clock(e, true).also { screenClock = it }
                else widgetClock ?: Clock(e, false).also { widgetClock = it }
                return block(clock)
            }
        }

        private var towns = SoftReference<Towns>(null)

        /** The towns to search. It is 11 MB and only for choosing a place, so
         *  it goes when the memory is wanted. */
        @Synchronized fun towns(context: Context): Towns = towns.get()
            ?: Towns(context.applicationContext.assets.open("towns.txt").use { it.readBytes() }).also { towns = SoftReference(it) }

        /** See LookBook.fillZones. Reads the towns only if a zone is missing. */
        fun fillZones(context: Context) = lookBook(context).fillZones { lat, lon -> towns(context).zoneAt(lat, lon, TimeZone.getDefault().id) }

        private var widgetClock: Clock? = null
        private var screenClock: Clock? = null
    }
}
