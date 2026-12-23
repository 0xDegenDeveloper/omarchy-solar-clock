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
    FILLED("On"), LINE("Off")
}

enum class LineKind(override val label: String) : Choice {
    SOLID("Solid"), DOTTED("Dotted")
}

/** WAVE colors each part of the wave by how high the sun or moon is then. */
enum class Fade(override val label: String) : Choice {
    NONE("Off"), WAVE("Follow the sky")
}

/** What marks now: a plain dot, or a face in glasses. It's the sun's face on the
 *  sun's wave, the moon's on the moon's, and a daisy for the seasons. */
enum class Dot(override val label: String) : Choice {
    PLAIN("Plain"), SUNSET("Sunset glasses"), SUNRISE("Sunrise glasses"), SUNSET_VAN("Van glasses")
}

/** How a look is drawn. */
data class Style(
    val background: Background = Background.SOLID,
    val font: TextFont = TextFont.SANS,
    val size: TextScale = TextScale.SMALL,
    val ink: InkColor = InkColor.AUTO,
    val shading: Shading = Shading.FILLED,
    val theme: Theme = Theme.PLAIN,
    val line: LineKind = LineKind.SOLID,
    val fade: Fade = Fade.NONE,
    val dot: Dot = Dot.PLAIN,
    /** Kept while the look has another theme, for coming back to. */
    val custom: Custom? = null,
    /** Whether the card follows the day; null leaves it to the theme. */
    val daily: Boolean? = null,
) {
    private val own: Custom? get() = custom.takeIf { theme == Theme.CUSTOM }

    /** The theme's, or someone's own. None for Plain. */
    val colors: ThemeColors? get() = own?.colors ?: theme.colors

    /** Whether the wave can be shaded or not. */
    val shades: Boolean get() = own?.let { it.colors.fill != null } ?: theme.shades

    /** Whether the whole card changes with the time of day. */
    val changes: Boolean get() = own?.changes ?: (colors != null && daily ?: theme.changes)

    /** The same, with the card following the day or not. */
    fun following(on: Boolean): Style =
        if (theme == Theme.CUSTOM) copy(custom = custom?.copy(changes = on)) else copy(daily = on.takeIf { it != theme.changes })

    /** In another theme, which starts with its own text colour. A card told to
     *  follow the day still does; one told not to was another theme's. */
    fun wearing(theme: Theme): Style =
        copy(theme = theme, ink = if (theme == Theme.PLAIN) ink else InkColor.AUTO, daily = daily.takeIf { it == true })

    /** Whether the wave's colors change along it, whatever the card does. */
    val fades: Boolean get() = fade == Fade.WAVE

    /** Whether to shade the wave: the look asks for it, and its theme can. */
    val shaded: Boolean get() = shading == Shading.FILLED && shades
}

/**
 * A saved design any number of widgets can use: its place, its style, and
 * what it shows. It opens on the first thing that is on, and that thing's
 * first view that is on.
 */
data class Look(
    val id: Int,
    val name: String,
    val place: Place?,
    val skies: List<SkySetting>,
    val style: Style,
) {
    fun opening(): Showing = open(skies.first { it.on }.sky)

    /** Showing one of its skies, at its first view. */
    fun open(sky: Sky): Showing = Showing(this, sky, of(sky).showing.first())

    fun of(sky: Sky): SkySetting = skies.first { it.sky == sky }

    /** How one sky is drawn: as the rest, unless it has a theme of its own. */
    fun styleOf(sky: Sky): Style = of(sky).own?.takeIf { it.on }?.let { style.wearing(it.theme).copy(dot = it.dot) } ?: style

    fun wearing(sky: Sky, own: Own): Look = change(sky) { it.copy(own = own) }

    /** Null if it is the last one on, which has to stay. */
    fun toggled(sky: Sky): Look? = change(sky) { it.copy(on = !it.on) }.takeIf { l -> l.skies.any { it.on } }

    fun toggled(sky: Sky, face: Face): Look? = change(sky) { s ->
        s.copy(faces = s.faces.map { if (it.face == face) it.copy(on = !it.on) else it })
    }.takeIf { it.of(sky).showing.isNotEmpty() }

    /** Any the order leaves out go last. */
    fun reordered(order: List<Sky>): Look =
        copy(skies = skies.sortedBy { s -> order.indexOf(s.sky).let { if (it < 0) order.size else it } })

    fun reordered(sky: Sky, order: List<Face>): Look =
        change(sky) { s -> s.copy(faces = s.faces.sortedBy { f -> order.indexOf(f.face).let { if (it < 0) order.size else it } }) }

    /** What the line under the wave says. */
    fun lines(sky: Sky, time: Boolean, fact: Boolean): Look = change(sky) { it.copy(time = time, fact = fact) }

    private fun change(sky: Sky, how: (SkySetting) -> SkySetting) =
        copy(skies = skies.map { if (it.sky == sky) how(it) else it })
}

/** What one widget draws: its look, and where its own taps have taken it. */
data class Showing(val look: Look, val sky: Sky, val face: Face) {
    val style: Style get() = look.styleOf(sky)

    /** What to offer switching to. Nothing, when there is only one. */
    val buttons: List<Sky> get() = look.skies.filter { it.on }.map { it.sky }.takeIf { it.size > 1 }.orEmpty()

    fun waveTapped(): Showing = copy(face = after(look.of(sky).showing, face))

    /** Switch to a sky, at its first view. Tapping the one showing goes to
     *  the next, as the ☀ ☾ icons do in Omarchy and on the Mac. */
    fun skyTapped(tapped: Sky): Showing {
        val on = look.skies.filter { it.on }.map { it.sky }
        return look.open(if (tapped == sky || tapped !in on) after(on, sky) else tapped)
    }

    private fun <T> after(all: List<T>, now: T): T = all[(all.indexOf(now) + 1) % all.size]
}
