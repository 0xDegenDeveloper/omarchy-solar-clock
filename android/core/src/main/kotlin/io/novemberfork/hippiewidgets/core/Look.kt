package io.novemberfork.hippiewidgets.core

/** One look setting's choice: what the app calls it. Stored by enum name. */
interface Choice { val label: String }

/** How much of the card shows behind the wave. */
enum class Background(override val label: String, val opacity: Float) : Choice {
    SOLID("Solid", 1f), SMOKED("Smoked", 0.5f), GLASS("Glass", 0.25f), NONE("None", 0f)
}

enum class TextFont(override val label: String, val family: String) : Choice {
    SANS("Sans", "sans-serif"), LIGHT("Light", "sans-serif-light"),
    CONDENSED("Narrow", "sans-serif-condensed"), MONO("Mono", "monospace")
}

enum class TextScale(override val label: String, val sp: Float) : Choice {
    TINY("10", 10f), SMALL("11", 11f), MEDIUM("12", 12f), LARGE("13", 13f)
}

/** PHONE is the colours Android makes from the wallpaper. */
enum class InkColor(override val label: String) : Choice {
    AUTO("Auto"), WHITE("White"), BLACK("Black"), PHONE("Phone")
}

enum class Shading(override val label: String) : Choice {
    FILLED("Shaded"), LINE("Line only")
}

/** The line under the wave: the time now and the next noon, and so on. */
enum class BottomLine(override val label: String) : Choice {
    SHOWN("Shown"), HIDDEN("Hidden")
}

/** How a look is drawn. */
data class Style(
    val background: Background = Background.SOLID,
    val font: TextFont = TextFont.SANS,
    val size: TextScale = TextScale.SMALL,
    val ink: InkColor = InkColor.AUTO,
    val shading: Shading = Shading.FILLED,
    val bottomLine: BottomLine = BottomLine.SHOWN,
    val theme: Theme = Theme.PLAIN,
)

/**
 * A saved design any number of widgets can use: its place, its style, and
 * what it opens on. `view` is "sun" or "moon". `state` steps through that
 * body's views a tap at a time, since a widget has no right click: 0 view 1,
 * 1 view 1's alternate, 2 view 2.
 */
data class Look(
    val id: Int,
    val name: String,
    val place: Place?,
    val view: String,
    val state: Int,
    val style: Style,
) {
    /** What the look opens on. */
    fun opening() = Showing(this, view, state)
}

/** What one widget draws: its look, and where its own taps have taken it. */
data class Showing(val look: Look, val view: String, val state: Int) {
    val mode: Int get() = if (state == 2) 1 else 0
    val alt: Boolean get() = state == 1

    fun waveTapped() = copy(state = (state + 1) % 3)

    /** Switch body; the view starts over. Tapping the one showing switches
     *  to the other, as the ☀ ☾ icons do in Omarchy and on the Mac. */
    fun viewTapped(name: String): Showing {
        val other = if (view == "sun") "moon" else "sun"
        return copy(view = if (name == view) other else name, state = 0)
    }
}
