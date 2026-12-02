package io.github.oxdegendeveloper.solarclock

import android.app.Application
import android.content.Context
import io.github.oxdegendeveloper.solarclock.core.Clock
import io.github.oxdegendeveloper.solarclock.core.Engine

/** Holds the engine: loading it takes a moment, so it is loaded once per
 *  process and shared by the widget and the screen. */
class SolarApp : Application() {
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

        private var widgetClock: Clock? = null
        private var screenClock: Clock? = null
    }
}
