# Hippie Widgets

The sun and the moon as a wave crossing the horizon, on Android, the Mac and Omarchy.

One repo, three shells, one engine. `engine/` is the astronomy (sun, moon, places). `omarchy/` is the bar widget. `apple/` is the Mac menu bar app. `android/` is the Android home-screen widget. `manifest.json` stays at the root, so Omarchy still installs this repo as a plugin.

## Omarchy

```bash
omarchy plugin add https://github.com/NovemberFork/hippie-widgets
```


Solar Clock (`io.novemberfork.hippiewidgets`), a standalone Omarchy bar widget for sunrise and sunset. It sits beside the stock `omarchy.weather` widget instead of replacing it, so Omarchy updates to Weather arrive untouched and nothing here needs syncing.

The bar icon is the sunrise or sunset glyph for whichever comes next; hover for the time and how soon. Click opens the popup, middle-click refetches.

The popup draws a sine crossing a dotted horizon at each sunrise and sunset: above the line is day, below it is night, and a dot marks now. Each crossing's clock time sits just above the horizon on the side the wave leaves empty: left of a sunrise, right of a sunset. Drag the wave left or right to look back or ahead, as far as four widths of the card (`SCRUB_REACH` in `engine/Sun.js`, about five days on the sun and moon, about four months on the lunar cycle); let go and it eases back to now. Clicking the wave switches views (below). A label that won't fit in its corner near the card's edge drops to the other empty corner, below the horizon. Hovering the bar icon says what's next, e.g. `Sunset @ 4:48 PM, 1h 02m`. The popup is as wide as Omarchy's Weather popup.

From sunrise onward the view is this morning through tomorrow morning. Before sunrise it is yesterday's sunset through today's sunset. In the popup, Tab or ←/→ steps to the neighbouring bar popup.

## Offline

Sunrise and sunset are computed on this machine (`engine/Astro.js`, the solar maths from Omarchy's Elsewhen widget), to within a minute of published tables. Clock times follow the place's own time zone when it was picked here, else this machine's. Nothing is fetched to draw the wave.

## The sun and the moon

The popup shows one at a time; the ☀ and ☾ icons on the right of the place line switch between them (clicking the one showing switches to the other). The choice is kept as `view` on the widget's bar entry in `~/.config/omarchy/shell.json`, `"sun"` (the default) or `"moon"`, and can be set from a terminal too:

```bash
omarchy bar set io.novemberfork.hippiewidgets view moon
```

Each body has two views. A left click on the wave switches between them; a right click on the first view shows its alternate. Every open, and every switch, starts on the plain first view.

| | Sun wave | Sun line | Moon wave | Moon line |
|---|---|---|---|---|
| View 1 | rise and set times | `7:08 PM now · Solar noon tomorrow 11:53 AM` | rise and set times | `7:08 PM now · Lunar noon tomorrow 6:13 AM` |
| View 1, right click | how long ago / until | `7:08 PM now · Solar noon in 16h 45m` | how long ago / until | `7:08 PM now · Lunar noon in 11h 5m` |
| View 2 | each whole day's and night's length, between measuring lines (days under the horizon, nights over it) | `Day 1m 7s shorter than yesterday` (the night moved the other way by as much) | the lunar cycle: full moons at the peaks, new moons in the troughs, dated | `53% · 8 days until new moon` |

Solar noon is the sun at its highest, midway between sunrise and sunset; lunar noon is the moon crossing the meridian, at its highest for the day.

The moon's path is its real height in the sky, crossing the horizon at moonrise and moonset. It is all computed offline (`engine/Moon.js`, Paul Schlyter's lunar orbit with its main perturbations); against the US Naval Observatory, rises and sets land within a few minutes and phases within a quarter hour.

Dragging works on every view: the rise-and-set waves slide by hours, the lunar cycle by weeks.

## Changing the place

It works like Omarchy's Weather: click the pinned place name (or press Return) and type a city. The offline list (Omarchy Elsewhen's `cities.json`, about 75 cities) answers at once; online, Open-Meteo's geocoder adds every other town. Pick one with ↑/↓ and Return, or click it. That runs `omarchy-weather-location --set`, the same command Weather's picker runs, so Weather and Sun always show the same place. ✕, or Return on an empty search, goes back to finding the place automatically.

A city picked here also keeps its time zone (`~/.local/state/hippie-widgets/zone.json`), so its sunrise and sunset show in its own clock time; the offset comes from `date` and this machine's tzdata, offline. A place set from Weather's picker, or found automatically, shows in this machine's zone.

## Location

It reads the same place as Omarchy's Weather widget, `~/.local/state/omarchy/settings/weather.json`, so changing the location in the Weather popup moves the sun too. With no place set it asks `geo.omarchy.org`, as Weather does, every `refreshMinutes`, and keeps the last answer in `~/.local/state/hippie-widgets/location.json` so it starts offline. Middle-click the icon to look again. A name with no coordinates is looked up once with Open-Meteo's geocoder. With `weather.json` holding coordinates, the widget never touches the network.

## Files

- `omarchy/BarWidget.qml`: the bar icon, following Omarchy's bar-widget contract (`open`, `close`, `opened`).
- `omarchy/Panel.qml`: location, the Open-Meteo request, timers, and the popup shell.
- `omarchy/HorizonChart.qml`: a wave crossing the horizon with its labels, for the sun or the moon.
- `engine/Moon.js`: the moon's position, rises and sets, and phase, offline.
- `engine/Astro.js`: the sun's position and each day's sunrise and sunset, offline.
- `engine/Sun.js`: sunrise/sunset instants in the location's zone, the wave's height, the labels.
- `omarchy/Location.js`: reading `weather.json`, adapted from `omarchy.weather` (MIT, see `LICENSE`).
- `engine/Places.js`, `engine/cities.json`: city search, offline and online, and zone offsets (`cities.json` is `omarchy.elsewhen`'s, MIT).

## Workarounds

Temporary code to delete when Omarchy fixes the underlying bug.

- **Two clicks to switch popups**: [omacom/omarchy#16648](https://github.com/omacom/omarchy/issues/16648). With a third-party popup open, a click on another bar icon only closed the popup. `Panel.qml` cuts the bar strip out of the popup's click-catching overlay (the `mask:` on `KeyboardPanel`, marked `WORKAROUND`), so a bar click reaches the bar in one go. Trade-offs: clicking empty bar space no longer closes the popup, and it reads `KeyboardPanel`'s private `_barStripSize`. Once #16648 is closed (fixes proposed in #16709 and #15335), delete the `mask:` block and this section. If a future Omarchy renames `_barStripSize`, reading the code suggests the mask would cover the bar again and switching would take two clicks, but that hasn't been tested.

## Settings

`refreshMinutes` on the widget's `shell.json` entry: how often to re-check where you are while no place is set. Default 60, minimum 10.

```bash
node engine/test/sun.js
node engine/test/moon-speed.js
```

## Mac

The menu bar app draws the same chart from `engine/` through JavaScriptCore. Click the icon for the panel. Click the wave to switch views, right-click the first view for the ago/until line, and drag or scroll to scrub; it eases back to now. Right-click the icon to refresh location or quit.

macOS 14 or later. The Swift command line tools are enough; Xcode is not required. If `swift` is missing, run `xcode-select --install`.

```bash
git clone https://github.com/NovemberFork/hippie-widgets
cd hippie-widgets
./apple/run.sh
```

That builds a release app, installs it at `/Applications/Hippie Widgets.app`, and opens it. Quit from the icon's menu. Open Hippie Widgets from Applications or Spotlight to start it again. It does not add itself to Login Items.

On macOS 26 and later the icon stays hidden until you allow it: System Settings → Menu Bar → Allow in the Menu Bar → Hippie Widgets. Right-click the icon and choose Settings to open that pane again, or to hide the icon. Opening Hippie Widgets from Applications or Spotlight also opens Settings.

The desktop widgets are inside the same app. Right-click the desktop, choose Edit Widgets, and add Sun, Moon, or Moon Phase. Each uses the same place and stays on that picture. They show a snapshot and do not scrub.

A picked city is kept in `~/Library/Application Support/Hippie Widgets/`. While the place is automatic, the app uses this Mac's location and time zone.

## Android

A home-screen widget and a small app, running the same `engine/` scripts in Rhino (a JavaScript engine in plain Java). `android/core` holds the engine bridge and what each view shows, ported from the Mac app's model; its tests check Rhino gives Node's exact answers. `android/app` draws the card into a picture for the widget, and has a screen for designing looks that also works as the clock where a launcher can't hold widgets.

On the widget, tap the wave to step through the views that are on, tap ☀ or ☾ to switch between the sun and the moon (when both are on), and tap the place to open the app on that widget's look. A tap changes only the widget tapped. It redraws every 15 minutes, on each tap, and when the clock or time zone changes. It does not scrub.

A look is a saved design: a name, a place, a style, and what it shows. That last is a list: the sun and the moon, each with its own list of views and a line under the wave that can have the time, a fact such as solar noon, both or neither. Everything in the lists can be turned off (one always stays on) or dragged into another order, and a widget opens on whatever is first. It is stored as one line of text (`core/Sky.kt`), and a sky added in a later version starts off in looks already made. Make as many as you like in the app and use any of them for any widget: a see-through sun on the home screen, a solid moon on the lock screen, a second city beside home. Placing a widget asks which look to use. To change it later, use the launcher's own edit button if it has one, or remove the widget and add it again. Editing a look redraws every widget using it.

A look's place comes from an offline list of about 238,000 towns, typed coordinates, or the device's location. The app has no internet permission. The towns are from [GeoNames](https://www.geonames.org/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)), cut down by `android/tools/build-towns.py`. Its style sets a theme (Plain, or one of twelve in `core/Theme.kt`), the background (solid, smoked, glass or none), font, text size, text color (unless a theme is on its own solid card), and whether the wave is shaded. Phone colour uses the colours Android 12 and later make from the wallpaper. Auto colour follows dark mode on a solid card, and the home screen's wallpaper on a see-through one. Android doesn't say what is behind a widget on the lock screen, so for a see-through one there, choose White or Black.

GitHub Actions builds the APK (`.github/workflows/android.yml`): Android's resource compiler has no ARM Linux build, so it can't be built on an Asahi machine. Each push touching `android/` or `engine/` runs the core tests and uploads `hippie-widgets-debug-apk`. Builds are signed with one debug key from the `ANDROID_DEBUG_KEYSTORE` secret, so each installs over the last; the log prints the certificate.

```bash
run=$(gh run list --workflow android.yml --limit 1 --json databaseId --jq '.[0].databaseId')
gh run download "$run" -n hippie-widgets-debug-apk -D /tmp/hippie-widgets-apk
adb install -r /tmp/hippie-widgets-apk/app-debug.apk
```

The core tests run anywhere with Java 17 or later, no Android SDK needed:

```bash
cd android && ./gradlew -PcoreOnly :core:test
```

The launcher must be able to hold widgets. On a Daylight DC-1, Sol's own home screen can't; Nova, Pro Launcher or the built-in Launcher3 can.
