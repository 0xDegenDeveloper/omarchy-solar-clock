package io.novemberfork.hippiewidgets.core

import org.mozilla.javascript.Context
import org.mozilla.javascript.Function
import org.mozilla.javascript.NativeArray
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined

/**
 * The shared astronomy scripts (the `.js` files in `engine/`, the same Omarchy and the
 * Mac app run), evaluated once in Rhino's interpreter. Like the Mac app's
 * JavaScriptCore engine, every file shares one global scope.
 *
 * Rhino ties a Context to a thread, so every call enters and leaves one;
 * calls are serialised, since the scope is shared.
 */
class Engine(sources: (String) -> String) {
    private val scope: ScriptableObject

    val scrubReach: Double
    val synodicMs: Double
    val eventPadMs: Double
    val phasePadMs: Double

    init {
        val cx = enter()
        try {
            scope = cx.initStandardObjects()
            for (name in FILES) {
                cx.evaluateString(scope, sources(name), name, 1, null)
            }
            cx.evaluateString(scope, HELPERS, "helpers.js", 1, null)
            check(scope.get("daylightCurve", scope) is Function) { "engine: daylightCurve missing" }
            scrubReach = constant("SCRUB_REACH", 1.2)
            synodicMs = constant("SYNODIC_MS", 29.530588853 * 86_400_000)
            eventPadMs = constant("EVENT_PAD_MS", 8 * 86_400_000.0)
            phasePadMs = constant("PHASE_PAD_MS", 150 * 86_400_000.0)
        } finally {
            Context.exit()
        }
    }

    private fun constant(name: String, fallback: Double): Double =
        (scope.get(name, scope) as? Number)?.toDouble() ?: fallback

    /** Calls a global engine function. Kotlin numbers, strings, booleans and
     *  null pass as they are; values the engine returned pass back in. */
    @Synchronized
    fun call(name: String, vararg args: Any?): Any? {
        val cx = enter()
        try {
            return callIn(cx, name, arrayOf(*args))
        } finally {
            Context.exit()
        }
    }

    private fun callIn(cx: Context, name: String, args: Array<Any?>): Any? {
        val fn = scope.get(name, scope) as? Function ?: error("engine: no function $name")
        val js = args.map { if (it == null) null else Context.javaToJS(it, scope) }.toTypedArray()
        val result = fn.call(cx, scope, scope, js)
        return if (result is Undefined) null else result
    }

    // Rhino builds joined strings lazily (ConsString), so read any CharSequence.
    fun string(name: String, vararg args: Any?): String = (call(name, *args) as? CharSequence)?.toString() ?: ""

    fun number(name: String, vararg args: Any?): Double? = (call(name, *args) as? Number)?.toDouble()

    private fun enter(): Context {
        val cx = Context.enter()
        // Android cannot load bytecode Rhino generates; the interpreter runs
        // everywhere. ES5 is all the engine uses.
        cx.optimizationLevel = -1
        cx.languageVersion = Context.VERSION_ES6
        return cx
    }

    companion object {
        /** Load order matters as on the Mac: Astro first, and Seasons, which
         *  is only here, after the files it uses. */
        val FILES = listOf("Astro.js", "Moon.js", "Sun.js", "Places.js", "Seasons.js", "Tones.js")

        // The same three closures the Mac app adds, for the engine's callbacks.
        // And the 24-hour clock, which only Android has: the engine's own two
        // clocks are wrapped here, so its files stay as every version has them.
        private const val HELPERS = """
            var hours24 = false;
            function setHours24(on) { hours24 = on; }
            var isoIn12 = clockFromIso, msIn12 = clockFromMs;
            clockFromIso = function(iso) {
              var match = hours24 && /T(\d{2}:\d{2})/.exec(String(iso || ""));
              return match ? match[1] : isoIn12(iso);
            };
            clockFromMs = function(ms, offset) {
              if (!hours24 || !isFinite(ms)) return msIn12(ms, offset);
              return clockFromIso(new Date(ms + (Number(offsetAt(offset, ms)) || 0) * 1000).toISOString());
            };
            function makeClock(offset) {
              return function(ms) { return clockFromMs(ms, offset); };
            }
            function makeWhen(now) {
              return function(ms) { return relativeWhen(ms - now, ms > now); };
            }
            function makeDate(offset) {
              var months = ["Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec"];
              return function(ms) {
                var d = new Date(ms + offsetAt(offset, ms) * 1000);
                return months[d.getUTCMonth()] + " " + d.getUTCDate();
              };
            }
        """
    }
}

/** Reading engine values: objects, arrays and their fields. */
internal fun Any?.field(key: String): Any? {
    val obj = this as? Scriptable ?: return null
    val v = ScriptableObject.getProperty(obj, key)
    return if (v == Scriptable.NOT_FOUND || v is Undefined) null else v
}

internal fun Any?.num(key: String): Double? = (field(key) as? Number)?.toDouble()

internal fun Any?.str(key: String): String? = field(key)?.let { if (it is String || it is CharSequence) it.toString() else null }

internal fun Any?.bool(key: String): Boolean = field(key) == true

internal fun Any?.items(): List<Any?> {
    val arr = this as? NativeArray ?: return emptyList()
    return (0 until arr.length.toInt()).map { arr.get(it, arr).let { v -> if (v is Undefined) null else v } }
}
