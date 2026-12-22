# Android Saved Looks Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Named looks, each with its own place, that any widget can be given when it is placed or later.

**Architecture:** A `LookBook` in `android/core` owns looks, each widget's state, and the move from the old settings, over a small key/value interface. The app backs that interface with SharedPreferences. The widget, the app's screen and a new picker all draw through one shared function.

**Tech Stack:** Kotlin, Android framework views (no AndroidX), kotlin-test/JUnit, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-22-android-saved-looks-design.md`

## Global Constraints

- minSdk 26, no new dependencies.
- The app module compiles only on GitHub Actions; core tests run locally with `cd android && ./gradlew -PcoreOnly :core:test`.
- Preferences file stays `solar-clock`. The old keys are read, never deleted.
- First look after an update is named `My look`. Names: trimmed, at most 24 characters, blank ignored.
- Work on branch `saved-looks`. Match the repo's plain-English comments and commit style (`Android: ...`), with the session's attribution line.

Paths below: `CORE` = `android/core/src/main/kotlin/io/github/oxdegendeveloper/solarclock/core`, `TEST` = the same under `src/test`, `APP` = `android/app/src/main/kotlin/io/github/oxdegendeveloper/solarclock`, `RES` = `android/app/src/main/res`.

## Review Focus

1. Updating with widgets already placed: they keep today's place, style and view (Task 2, `oldSettingsBecomeTheFirstLook`).
2. Two widgets with the same look: a tap on one leaves the other alone (Task 2, `tapsStayOnOneWidget`).
3. A look deleted while widgets use it: they draw the first look, not a blank (Task 2, `deletingMovesWidgetsToTheFirst`).
4. Restoring to a new phone, where old and new widget ids can overlap: each widget keeps its look (Task 2, `restoreHandlesOverlappingIds`).
5. Two places drawn in turn: each shows its own moon, without recomputing it every time (Task 1).

---

### Task 1: Moon events cached per place

`Clock` remembers moon events for one place. Alternating places would recompute the slowest part on every redraw.

**Files:** Modify `CORE/Clock.kt`; Test `TEST/EngineTest.kt`

**Interfaces:** Produces `internal var moonEventRuns: Int` on `Clock`, counting engine `moonEvents` calls. Public signatures unchanged.

- [ ] **Step 1: Failing test** in `EngineTest`:

```kotlin
@Test fun placesKeepTheirOwnMoon() {
    val tokyo = Place("Tokyo", "", 35.6895, 139.69171, "Asia/Tokyo")
    val shared = Clock(engine)
    val a = shared.snapshot(home, "moon", 0, false, now)
    val b = shared.snapshot(tokyo, "moon", 0, false, now)
    assertEquals(a, shared.snapshot(home, "moon", 0, false, now))
    assertEquals(b, shared.snapshot(tokyo, "moon", 0, false, now))
    assertEquals(b, Clock(engine).snapshot(tokyo, "moon", 0, false, now))
    assertEquals(2, shared.moonEventRuns)
}
```

- [ ] **Step 2:** Run the core tests. Expected: compile failure, `moonEventRuns` unresolved.
- [ ] **Step 3:** Replace `cacheKey`/`cachedMoonEvents` with the cached hour and a map from `"$lat|$lon"` to events. When the hour changes, clear the map and `cachedPhases`. Phases don't depend on place.
- [ ] **Step 4:** Run the core tests. Expected: all pass.
- [ ] **Step 5:** Commit `Android: remember each place's moon.`

### Task 2: The look book

**Files:** Create `CORE/Look.kt`, `CORE/LookBook.kt`; Test `TEST/LookBookTest.kt`

**Interfaces — Produces:**

```kotlin
// Look.kt: Choice, Background, TextFont, TextScale, InkColor, Shading, BottomLine and
// Style's fields copied unchanged from APP/Style.kt (Task 3 removes the originals).
data class Look(val id: Int, val name: String, val place: Place?, val view: String, val state: Int, val style: Style)
/** What one widget draws. */
data class Showing(val look: Look, val view: String, val state: Int) {
    val mode: Int   // 1 when state == 2, else 0
    val alt: Boolean // state == 1
}

// LookBook.kt
interface Settings {
    fun get(key: String): String?
    fun edit(changes: Map<String, String?>)  // one atomic write; null removes
}
class LookBook(private val settings: Settings) {
    fun looks(): List<Look>               // never empty; moves old settings on first use
    fun look(id: Int): Look               // the first look when id is unknown
    fun save(look: Look)                  // ignores an unknown id; blank name keeps the old one
    fun copy(id: Int): Look               // appended, named "<name> copy", new id
    fun delete(id: Int): Boolean          // false for the last look
    var editing: Int                      // the look chosen in the app; falls back to the first
    fun showing(widget: Int): Showing
    fun assign(widget: Int, look: Int)    // clears the widget's own view and state
    fun tapWave(widget: Int)              // state steps 0, 1, 2, 0
    fun tapView(widget: Int, name: String) // state 0; tapping the one showing gives the other
    fun forget(widget: Int)
    fun restore(old: IntArray, new: IntArray)
}
```

Keys: `looks` (ids, comma-separated, in order), `nextLook` (ids are never reused), `editing`; `look.<id>.` + `name detail latitude longitude zone view state background font size ink shading bottomLine`, with the look's own name under `look.<id>.title`; `widget.<id>.look|view|state`. Old keys are the same words with no prefix. Unknown enum names, views and states fall back to the defaults (`sun`, 0, `Style()`), as `Store` does now.

- [ ] **Step 1: Failing tests.** `LookBookTest` uses a `MutableMap`-backed `Settings`; `home` and `tokyo` are `Place`s, `book` starts from an empty map unless stated.

```kotlin
@Test fun startsWithOneLook() {
    assertEquals(listOf(Look(1, "My look", null, "sun", 0, Style())), book.looks())
}
@Test fun oldSettingsBecomeTheFirstLook() {
    val old = book("name" to "Tokyo", "detail" to "Japan", "latitude" to "35.6895", "longitude" to "139.69171",
        "zone" to "Asia/Tokyo", "view" to "moon", "state" to "2", "background" to "GLASS", "bottomLine" to "HIDDEN")
    val s = old.showing(42)
    assertEquals("My look", s.look.name)
    assertEquals(Place("Tokyo", "Japan", 35.6895, 139.69171, "Asia/Tokyo"), s.look.place)
    assertEquals("moon", s.view); assertEquals(1, s.mode)
    assertEquals(Style(background = Background.GLASS, bottomLine = BottomLine.HIDDEN), s.look.style)
}
@Test fun looksKeepTheirOwnPlaceAndStyle() {
    val b = book.copy(1)
    book.save(b.copy(name = "Lock", place = tokyo, view = "moon", style = Style(ink = InkColor.WHITE)))
    book.save(book.look(1).copy(place = home))
    assertEquals(home, book.look(1).place); assertEquals(tokyo, book.look(b.id).place)
    assertEquals(Style(), book.look(1).style)
    assertEquals(listOf("My look", "Lock"), book.looks().map { it.name })
}
@Test fun namesAreTidied() {
    book.save(book.look(1).copy(name = "  Home  ")); assertEquals("Home", book.look(1).name)
    book.save(book.look(1).copy(name = "  ")); assertEquals("Home", book.look(1).name)
    book.save(book.look(1).copy(name = "x".repeat(40))); assertEquals(24, book.look(1).name.length)
}
@Test fun tapsStayOnOneWidget() {
    book.assign(10, 1); book.assign(11, 1)
    book.tapWave(10); assertEquals(1, book.showing(10).state)
    book.tapView(10, "moon"); assertEquals("moon", book.showing(10).view); assertEquals(0, book.showing(10).state)
    book.tapView(10, "moon"); assertEquals("sun", book.showing(10).view)
    repeat(3) { book.tapWave(10) }; assertEquals(0, book.showing(10).state)
    assertEquals(Showing(book.look(1), "sun", 0), book.showing(11))
    assertEquals("sun", book.look(1).view)
}
@Test fun editsReachWidgets() {
    book.assign(10, 1); book.tapWave(10)
    book.save(book.look(1).copy(style = Style(background = Background.NONE)))
    assertEquals(Background.NONE, book.showing(10).look.style.background)
    assertEquals(1, book.showing(10).state)          // a style edit keeps the widget's own tap
    book.save(book.look(1).copy(view = "moon"))
    assertEquals("moon", book.showing(10).view); assertEquals(0, book.showing(10).state)
    book.tapWave(10); book.save(book.look(1).copy(place = tokyo))
    assertEquals(0, book.showing(10).state)
}
@Test fun deletingMovesWidgetsToTheFirst() {
    val b = book.copy(1); book.assign(10, b.id); book.tapWave(10); book.editing = b.id
    assertTrue(book.delete(b.id))
    assertEquals(Showing(book.look(1), "sun", 0), book.showing(10))
    assertEquals(1, book.editing)
    assertFalse(book.delete(1))
    assertTrue(book.copy(1).id != b.id)
}
@Test fun restoreHandlesOverlappingIds() {
    val b = book.copy(1); book.assign(10, 1); book.assign(11, b.id)
    book.restore(intArrayOf(10, 11), intArrayOf(11, 12))
    assertEquals(1, book.showing(11).look.id); assertEquals(b.id, book.showing(12).look.id)
}
@Test fun forgottenWidgetsStartOver() {
    val b = book.copy(1); book.assign(10, b.id); book.forget(10)
    assertEquals(1, book.showing(10).look.id)
}
```

- [ ] **Step 2:** Run the core tests. Expected: compile failure, `LookBook` unresolved.
- [ ] **Step 3:** Implement both files. A widget with no `view`/`state` of its own uses its look's. To find a look's widgets when saving or deleting, keep a `widgets` key listing ids that have entries. An unassigned widget that is tapped is assigned the first look, so it is listed too. `restore` reads every old entry before writing any.
- [ ] **Step 4:** Run the core tests. Expected: all pass.
- [ ] **Step 5:** Commit `Android: keep named looks, and each widget's own state.`

### Task 3: Each widget draws its own look

**Files:** Modify `APP/Store.kt`, `APP/Style.kt`, `APP/SolarWidget.kt`, `APP/Renderer.kt` (imports), `APP/MainActivity.kt`; Create `APP/Picture.kt`

**Interfaces:**
- Consumes: Task 2.
- Produces:

```kotlin
// Store.kt: replaces class Store
fun lookBook(context: Context): LookBook
// Style.kt: the enums and data class are gone; what needs a Context stays
fun Style.resolveInk(context: Context): Renderer.Ink
fun wallpaperColors(context: Context): WallpaperColors?
// Picture.kt: the snapshot, title and Renderer.draw call the widget and app each had. Call off the main thread.
fun drawShowing(context: Context, showing: Showing, widthPx: Int, heightPx: Int, noPlace: String): Bitmap
// SolarWidget companion
const val EXTRA_WIDGET = "widget"
fun refresh(context: Context, id: Int)   // redraws one
```

- [ ] **Step 1:** Write `lookBook`. `Settings.get` returns `prefs.all[key]?.toString()`, because the old `state` was stored as an Int. `edit` makes one `prefs.edit()` with `apply()`.
- [ ] **Step 2:** Move the drawing into `Picture.kt` and `Style.kt` as above. The "Couldn't compute the sky" message stays; `noPlace` is each caller's existing message.
- [ ] **Step 3:** In `SolarWidget`, taps carry `EXTRA_WIDGET`, act on that id through `tapWave`/`tapView`, and redraw only it. Give every per-widget PendingIntent the data URI `solarclock://widget/<id>/<action>`; without it Android treats all widgets' intents as one and the last widget drawn receives every tap. Ignore a tap with no id. `onDeleted` forgets each id; `onRestored` calls `restore`, then redraws the new ids.
- [ ] **Step 4:** The place tap opens `MainActivity` with `EXTRA_WIDGET` and flags `NEW_TASK or CLEAR_TOP or SINGLE_TOP`.
- [ ] **Step 5:** Point `MainActivity` at `book.look(book.editing)` wherever it used `store`, saving edits with `book.save`. Preview taps change the look's `view`/`state` by the same rules as `tapWave`/`tapView`.
- [ ] **Step 6:** Run the core tests, and `grep -rn "Store(" android/app/src`. Expected: tests pass, no matches.
- [ ] **Step 7:** Commit `Android: let each widget keep its own look.`

### Task 4: Choosing a look for a widget

**Files:** Create `APP/PickLookActivity.kt`; Modify `android/app/src/main/AndroidManifest.xml`, `RES/xml/solar_widget_info.xml`, `APP/MainActivity.kt` (make `keepClearOfBars` and `backdrop` shared, in a new `APP/Page.kt`)

**Interfaces:**
- Consumes: `lookBook`, `drawShowing`, `SolarWidget.refresh`.
- Produces: `PickLookActivity`, started with `AppWidgetManager.EXTRA_APPWIDGET_ID`.

- [ ] **Step 1:** Manifest: `.PickLookActivity`, `exported="true"`, with an `android.appwidget.action.APPWIDGET_CONFIGURE` intent filter. Widget info: `android:configure` with the full class name and `android:widgetFeatures="reconfigurable"`. Leave out `configuration_optional`, which would skip the list on placement.
- [ ] **Step 2:** In `onCreate`, `setResult(RESULT_CANCELED, <intent with the id>)` first. Finish at once if the id is missing or invalid.
- [ ] **Step 3:** Title `Choose a look`. One row per look: its picture (160dp tall, on the wallpaper backdrop unless solid) above `<name>  ·  <place name, or "No place yet">`. Pictures are drawn on one background thread and set as each is ready. Each row's content description is that text.
- [ ] **Step 4:** Choosing a row calls `assign`, then `SolarWidget.refresh`, then `setResult(RESULT_OK, <intent with the id>)` and `finish()`. Android doesn't send the first update when a widget has a configure screen, so the refresh is required. It also calls `scheduleTicks`.
- [ ] **Step 5:** A last line reads `Make and edit looks in the Solar Clock app.`
- [ ] **Step 6:** Commit `Android: choose a look when placing a widget.`

### Task 5: Looks in the app

**Files:** Modify `APP/MainActivity.kt`, `README.md` (Android section), `android/app/build.gradle.kts`

**Interfaces:** Consumes everything above.

- [ ] **Step 1:** Above the preview, a horizontally scrolling row of chips: one per look in the existing chip style, then `+ New`. Choosing one sets `book.editing` and refreshes every control on the page, so `addChoices` rows need a re-mark hook. `+ New` copies the look showing, selects it and opens Rename.
- [ ] **Step 2:** Under the preview, `Rename` and `Delete` buttons. Rename is an `AlertDialog` with a one-line field. Delete confirms with `Delete "<name>"? Widgets using it will switch to "<first remaining look>".` and is disabled when one look is left.
- [ ] **Step 3:** Opened from a widget (`onCreate` and `onNewIntent`): set `editing` to that widget's look, and show a `Use a different look for this widget` button that starts `PickLookActivity` for it. On return, select the newly chosen look. Hide the button when opened from the launcher.
- [ ] **Step 4:** Search results and "Use this device's location" set the place of the look being edited when the request began, not whichever is selected when the answer arrives.
- [ ] **Step 5:** Copy: under the preview, `This is what a widget with this look opens on. Tap the wave for the next view; tap ☀ or ☾ to switch between the sun and the moon.` The place heading becomes `Place for this look: ...`.
- [ ] **Step 6:** README: replace "The look is shared by every Solar Clock widget on the device" with how looks, places and per-widget taps work, plus the White/Black advice for a see-through lock-screen widget. Set `versionCode = 7`, `versionName = "0.2.0"`.
- [ ] **Step 7:** Run the core tests. Expected: all pass. Commit `Android: make, name and delete looks in the app.`

### Task 6: Build and try it

- [ ] **Step 1:** With Matt's go-ahead, push `saved-looks`, then `gh run watch` its Android run. Expected: green, with `solar-clock-debug-apk` attached. Fix compile errors and repeat.
- [ ] **Step 2:** Install over the current version, without uninstalling. On the device check:
  - widgets already placed look the same as before;
  - two home widgets with different looks and cities each keep their own taps;
  - backing out of the list adds nothing;
  - a lock-screen widget offers the list, or else can be changed by tapping its place;
  - editing a look redraws its widgets and no others change;
  - deleting a look in use moves its widget to the first look.
- [ ] **Step 3:** Report what was checked and what wasn't. Merge only when Matt says so.
