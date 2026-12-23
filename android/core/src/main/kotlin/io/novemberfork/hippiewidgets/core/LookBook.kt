package io.novemberfork.hippiewidgets.core

/** Where the look book is kept: plain text by key. */
interface Settings {
    fun get(key: String): String?

    /** One write, all or nothing; null removes the key. */
    fun edit(changes: Map<String, String?>)
}

/**
 * The saved looks, and which one each widget uses. A widget is linked to its
 * look, so an edit reaches every widget using it, but taps are the widget's
 * own. A widget with no look, or whose look is gone, uses the first.
 *
 * Before there were looks, one place and style were kept under bare keys
 * ("latitude", "font"); they become the first look and are left as they were.
 */
class LookBook(private val settings: Settings) {

    /** In the order they were made. Never empty. */
    fun looks(): List<Look> = ids().map { read("look.$it.", it, settings.get("look.$it.title") ?: FIRST_NAME) }

    /** The look, or the first one if there is none by that id. */
    fun look(id: Int): Look = looks().let { all -> all.firstOrNull { it.id == id } ?: all.first() }

    /** Keeps an edited look. If what it opens on or its place changed, its
     *  widgets go back to that, forgetting their own taps. */
    fun save(look: Look) {
        val old = looks().firstOrNull { it.id == look.id } ?: return
        val changes = write(look.copy(name = tidy(look.name).ifEmpty { old.name }))
        if (look.view != old.view || look.state != old.state || look.place != old.place) {
            widgetsOf(look.id).forEach { changes += untapped(it) }
        }
        settings.edit(changes)
    }

    /** A new look that starts out the same as this one. */
    fun copy(id: Int): Look {
        val from = look(id)
        val ids = ids()
        val new = settings.get("nextLook")?.toIntOrNull() ?: (ids.max() + 1)
        val made = from.copy(id = new, name = tidy("${from.name} copy"))
        settings.edit(write(made) + mapOf("looks" to (ids + new).joinToString(","), "nextLook" to "${new + 1}"))
        return made
    }

    /** Its widgets move to the first look. False for the last look, which
     *  has to stay. */
    fun delete(id: Int): Boolean {
        val left = ids() - id
        if (left.isEmpty() || left.size == ids().size) return false
        val changes = mutableMapOf<String, String?>("looks" to left.joinToString(","))
        (FIELDS + "title").forEach { changes["look.$id.$it"] = null }
        widgetsOf(id).forEach {
            changes["widget.$it.look"] = "${left.first()}"
            changes += untapped(it)
        }
        settings.edit(changes)
        return true
    }

    /** The look open in the app. */
    var editing: Int
        get() = look(settings.get("editing")?.toIntOrNull() ?: 0).id
        set(value) = settings.edit(mapOf("editing" to "$value"))

    fun showing(widget: Int): Showing {
        val look = look(settings.get("widget.$widget.look")?.toIntOrNull() ?: 0)
        return Showing(
            look,
            view(settings.get("widget.$widget.view")) ?: look.view,
            state(settings.get("widget.$widget.state")) ?: look.state,
        )
    }

    fun assign(widget: Int, look: Int) =
        settings.edit(untapped(widget) + listed(widgets() + widget) + ("widget.$widget.look" to "$look"))

    fun tapWave(widget: Int) = keep(widget, showing(widget).waveTapped())

    fun tapView(widget: Int, name: String) = keep(widget, showing(widget).viewTapped(name))

    fun forget(widget: Int) =
        settings.edit(untapped(widget) + listed(widgets() - widget) + ("widget.$widget.look" to null))

    /** After a restore from backup, when the system renumbers the widgets.
     *  New ids can be other widgets' old ones, so read all, then write. */
    fun restore(old: IntArray, new: IntArray) {
        val moved = old.zip(new).filter { (from, _) -> from in widgets() }
        val changes = mutableMapOf<String, String?>()
        for (id in old + new) WIDGET_FIELDS.forEach { changes["widget.$id.$it"] = null }
        for ((from, to) in moved) WIDGET_FIELDS.forEach { changes["widget.$to.$it"] = settings.get("widget.$from.$it") }
        val kept = widgets() - (old + new).toSet() + moved.map { it.second }
        settings.edit(changes + listed(kept))
    }

    private fun keep(widget: Int, now: Showing) = settings.edit(
        listed(widgets() + widget) + mapOf(
            "widget.$widget.look" to "${now.look.id}",
            "widget.$widget.view" to now.view,
            "widget.$widget.state" to "${now.state}",
        ),
    )

    /** The widgets with something kept about them. */
    private fun widgets(): List<Int> = numbers(settings.get("widgets"))

    private fun listed(widgets: List<Int>) = mapOf("widgets" to widgets.distinct().joinToString(","))

    private fun widgetsOf(look: Int) = widgets().filter { showing(it).look.id == look }

    private fun untapped(widget: Int) =
        mapOf<String, String?>("widget.$widget.view" to null, "widget.$widget.state" to null)

    private fun ids(): List<Int> = numbers(settings.get("looks")).ifEmpty { begin() }

    /** Makes the first look, from the old settings if there are any. The
     *  widget draws on its own thread, so only one caller gets to do it. */
    private fun begin(): List<Int> = synchronized(LookBook::class.java) {
        numbers(settings.get("looks")).ifEmpty {
            settings.edit(write(read("", 1, FIRST_NAME)) + mapOf("looks" to "1", "nextLook" to "2"))
            listOf(1)
        }
    }

    private fun read(prefix: String, id: Int, name: String): Look {
        fun text(key: String) = settings.get(prefix + key)
        val lat = text("latitude")?.toDoubleOrNull()
        val lon = text("longitude")?.toDoubleOrNull()
        val place = if (lat == null || lon == null) null
        else Place(text("name") ?: "", text("detail") ?: "", lat, lon, text("zone") ?: "")
        val d = Style()
        val style = Style(
            choice(text("background"), d.background), choice(text("font"), d.font), choice(text("size"), d.size),
            choice(text("ink"), d.ink), choice(text("shading"), d.shading), choice(text("bottomLine"), d.bottomLine),
            choice(text("theme"), d.theme),
        )
        return Look(id, name, place, view(text("view")) ?: "sun", state(text("state")) ?: 0, style)
    }

    private fun write(look: Look): MutableMap<String, String?> {
        val s = look.style
        return mapOf(
            "title" to look.name,
            "name" to look.place?.name,
            "detail" to look.place?.detail,
            "latitude" to look.place?.latitude?.toString(),
            "longitude" to look.place?.longitude?.toString(),
            "zone" to look.place?.zone,
            "view" to look.view,
            "state" to "${look.state}",
            "background" to s.background.name,
            "font" to s.font.name,
            "size" to s.size.name,
            "ink" to s.ink.name,
            "shading" to s.shading.name,
            "bottomLine" to s.bottomLine.name,
            "theme" to s.theme.name,
        ).mapKeysTo(mutableMapOf()) { "look.${look.id}.${it.key}" }
    }

    private fun view(text: String?) = text?.takeIf { it == "sun" || it == "moon" }
    private fun state(text: String?) = text?.toIntOrNull()?.takeIf { it in 0..2 }
    private fun numbers(text: String?) = text.orEmpty().split(",").mapNotNull { it.toIntOrNull() }
    private fun tidy(name: String) = name.trim().take(MAX_NAME).trim()

    private inline fun <reified T : Enum<T>> choice(text: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == text } ?: default

    companion object {
        const val FIRST_NAME = "My look"
        const val MAX_NAME = 24
        private val WIDGET_FIELDS = listOf("look", "view", "state")
        private val FIELDS = listOf(
            "name", "detail", "latitude", "longitude", "zone", "view", "state",
            "background", "font", "size", "ink", "shading", "bottomLine", "theme",
        )
    }
}
