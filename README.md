<img src="brand/icon.svg" width="112" alt="A sun in a headband and sunset-colored glasses, not smiling">

# Hippie Widgets

The sun and the moon as a wave crossing the horizon, on Android and the Mac. For Omarchy, see [hippie-widgets-omarchy](https://github.com/NovemberFork/hippie-widgets-omarchy). See it at [hippie-widgets.novemberfork.io](https://hippie-widgets.novemberfork.io).

`engine/` is the astronomy (sun, moon, places), shared by every version. `android/` is the Android home-screen widget and its app. `apple/` is the Mac menu bar app. `brand/` is the icon, and how to replace it.

## Android

A home-screen widget and a small app, running the same `engine/` scripts in Rhino (a JavaScript engine in plain Java). `android/core` holds the engine bridge and what each view shows, ported from the Mac app's model; its tests check Rhino gives Node's exact answers. `android/app` draws the card into a picture for the widget, and has a screen for designing looks that also works as the clock where a launcher can't hold widgets.

On the widget, tap the wave to step through the views that are on, tap ☀, ☾ or ◔ to switch between the sun, the moon and the seasons (when more than one is on), and tap the place to open the app on that widget's look. A tap changes only the widget tapped. It redraws every 15 minutes, on each tap, and when the clock or time zone changes. Times are in 12 or 24 hours, whichever the phone is set to (`core/Engine.kt` wraps the engine's clocks, so the engine itself still writes 12 hours everywhere else). A screen reader hears what the widget shows, and what tapping each part does (`core/Spoken.kt`). It does not scrub.

A look is a saved design: a name, a place, a style, and what it shows. That last is a list: the sun, the moon and the seasons, each with its own list of views and a line under the wave that can have the time, a fact such as solar noon, both or neither. Seasons starts off. Everything in the lists can be turned off (one always stays on) or dragged into another order, and a widget opens on whatever is first. It is stored as one line of text (`core/Sky.kt`), and a sky added in a later version starts off in looks already made. Make as many as you like in the app and use any of them for any widget: a see-through sun on the home screen, a solid moon on the lock screen, a second city beside home. Placing a widget asks which look to use. To change it later, use the launcher's own edit button if it has one, or remove the widget and add it again. Editing a look redraws every widget using it.

A look's place comes from an offline list of about 238,000 towns, typed coordinates, or the device's location. The app has no internet permission. The towns are from [GeoNames](https://www.geonames.org/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)), cut down by `android/tools/build-towns.py`. Its style sets a theme (Plain, one of sixteen in `core/Theme.kt`, or Custom: colors of its own for the card, text, dot and one to seven layers, `core/Custom.kt`), the background (solid, smoked, glass or none), font, text size, text color (unless a theme is on its own solid card), whether the wave is shaded (for themes with a color for it), whether its line is dotted, and whether its colors follow the sky: the theme's own while the sun (or on its own wave, the moon) is up, blue while it's down, and sunrise's and sunset's between (`core/Fade.kt`). The dot on the wave can be the sun from the icon, in any of its glasses, except on the moon's. The app's own icon is chosen in Settings (`Icons.kt`); both sets of pictures are made by `tools/update-icon` (`brand/README.md`). Whole Day changes its card with the time as well. Phone colour uses the colours Android 12 and later make from the wallpaper. Auto colour follows dark mode on a solid card, and the home screen's wallpaper on a see-through one. Android doesn't say what is behind a widget on the lock screen, so for a see-through one there, choose White or Black.

The app's own screens follow the phone's dark mode, in the van's brown and teal (`res/values-night`), unless Settings says day or night; widgets don't take part (`Screen.kt`). Its credits page says whose work it uses, with the full licenses: `core/build.gradle.kts` collects them from the Rhino jar and `android/licenses`, so anything new the app ships needs adding there and in `fillCredits`.

The phone's widget list shows a picture of a new look, drawn by `tools/update-widget-preview`. On Android 15 and later it shows your first look instead, once you have opened and left the app with a place set.

GitHub Actions builds the APK (`.github/workflows/android.yml`): Android's resource compiler has no ARM Linux build, so it can't be built on an Asahi machine. Each push touching `android/` or `engine/` runs the core tests and uploads `hippie-widgets-debug-apk`. Builds are signed with one debug key from the `ANDROID_DEBUG_KEYSTORE` secret, so each installs over the last; the log prints the certificate.

```bash
run=$(gh run list --workflow android.yml --limit 1 --json databaseId --jq '.[0].databaseId')
gh run download "$run" -n hippie-widgets-debug-apk -D /tmp/hippie-widgets-apk
adb install -r /tmp/hippie-widgets-apk/app-debug.apk
```

`.github/workflows/emulator.yml` walks through the app on Android 8 and 15 emulators, on GitHub: every screen by day and night, the loading screen, and real widgets, bound and tapped as a launcher would. It fails if anything crashes or a tap doesn't do its job, and keeps the pictures, with what a screen reader finds on each. The walk is `android/app/src/androidTest`, a separate app that never ships. It wipes the app's settings, so it's only for emulators.

```bash
run=$(gh run list --workflow emulator.yml --limit 1 --json databaseId --jq '.[0].databaseId')
gh run download "$run" -n tour-api35 -D /tmp/hippie-widgets-tour
```

The core tests run anywhere with Java 17 or later, no Android SDK needed:

```bash
cd android && ./gradlew -PcoreOnly :core:test
```

The launcher must be able to hold widgets. On a Daylight DC-1, Sol's own home screen can't; Nova, Pro Launcher or the built-in Launcher3 can.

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

## The engine

Plain JavaScript with no dependencies, so each platform can run it as it is. Everything is computed on the device, and nothing is fetched to draw a wave. The Omarchy plugin keeps a copy, which its `tools/update-engine` brings up to date from here.

- `engine/Astro.js`: the sun's position and each day's sunrise and sunset, to within about a minute of official tables, near the poles too. The method is from Jean Meeus's *Astronomical Algorithms*, as in NOAA's solar calculator.
- `engine/Moon.js`: the moon's position, rises and sets, and phase, from Paul Schlyter's lunar orbit with its main perturbations. Against the US Naval Observatory, rises and sets land within a few minutes and phases within a quarter hour.
- `engine/Sun.js`: sunrise and sunset instants in the place's zone, the wave's height, the labels.
- `engine/Seasons.js`: the length of every day of the year, and how much of the year has gone. Only Android uses it so far.
- `engine/Tones.js`: which colors suit a moment, by the sun's height or the season, and which season it is. Names and amounts only; the colors are each app's.
- `engine/Places.js`, `engine/cities.json`: the Mac's and Omarchy's city search, offline and online, and zone offsets (`cities.json` is 800 cities from [GeoNames](https://www.geonames.org/), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), chosen by `tools/build-cities.py`). Android has its own offline list instead.

What each view shows:

| | Sun wave | Sun line | Moon wave | Moon line |
|---|---|---|---|---|
| View 1 | rise and set times | `7:08 PM now · Solar noon tomorrow 11:53 AM` | rise and set times | `7:08 PM now · Lunar noon tomorrow 6:13 AM` |
| View 1, right click | how long ago / until | `7:08 PM now · Solar noon in 16h 45m` | how long ago / until | `7:08 PM now · Lunar noon in 11h 5m` |
| View 2 | each whole day's and night's length, between measuring lines (days under the horizon, nights over it) | `Day 1m 7s shorter than yesterday` (the night moved the other way by as much) | the lunar cycle: full moons at the peaks, new moons in the troughs, dated | `53% · 8 days until new moon` |

Android also has the seasons, off until you turn them on:

| | Seasons | Line |
|---|---|---|
| Year of daylight | how long each day of this year is, as a wave around 12 hours, with the longest and shortest dated | `9h 7m today · 8s longer than yesterday` |
| Year so far | how much of the year has gone, in twelve steps | `7:03 AM now · 9 days left` |
| Time of year | which season it is and how far into it, on a bar in the year's colors | `7:03 AM now · 87 days until spring` |

Near the equator the year is drawn nearly flat, because it is. Where the sun stays up or down for weeks, the date is the middle of them.

Solar noon is the sun crossing the meridian, at its highest for the day and all but midway between sunrise and sunset; lunar noon is the moon crossing the meridian, at its highest for the day.

The moon's path is its real height in the sky, crossing the horizon at moonrise and moonset. It is all computed offline (`engine/Moon.js`, Paul Schlyter's lunar orbit with its main perturbations); against the US Naval Observatory, rises and sets land within a few minutes and phases within a quarter hour.

```bash
node engine/test/sun.js
node engine/test/moon-speed.js
node engine/test/seasons.js
node engine/test/accuracy.js
node engine/test/zones.js
node engine/test/tones.js
```

## License

[PolyForm Shield 1.0.0](LICENSE). You can read, use and change it for anything, including at work, except to provide something that competes with Hippie Widgets, paid or free. That makes it source available, not open source. Versions from before December 23, 2026 were MIT and stay so.

The towns and cities are from GeoNames, under CC BY 4.0. The Android app's credits page lists what else it is built on.
