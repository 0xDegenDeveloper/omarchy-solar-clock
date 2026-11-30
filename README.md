# Solar Clock

`io.github.0xdegendeveloper.solar-clock`

Install with:

```bash
omarchy plugin add https://github.com/0xDegenDeveloper/omarchy-solar-clock
```


A standalone Omarchy bar widget for sunrise and sunset. It sits beside the stock `omarchy.weather` widget instead of replacing it, so Omarchy updates to Weather arrive untouched and nothing here needs syncing.

The bar icon is the sunrise or sunset glyph for whichever comes next; hover for the time and how soon. Click opens the popup, middle-click refetches.

The popup draws a sine crossing a dotted horizon at each sunrise and sunset: above the line is day, below it is night, and a dot marks now. Each crossing's clock time sits just above the horizon on the side the wave leaves empty: left of a sunrise, right of a sunset. Drag the wave left or right to look back or ahead, as far as a full drag from one edge of the card to the other and a little more (`SCRUB_REACH` in `Sun.js`, 1.2 chart widths, about 40 hours); let go and it eases back to now. Clicking the wave steps through three views (below). A label that won't fit in its corner near the card's edge drops to the other empty corner, below the horizon. Hovering the bar icon says what's next, e.g. `Sunset @ 4:48 PM, 1h 02m`. The popup is as wide as Omarchy's Weather popup.

From sunrise onward the view is this morning through tomorrow morning. Before sunrise it is yesterday's sunset through today's sunset. In the popup, Tab or ←/→ steps to the neighbouring bar popup.

## Offline

Sunrise and sunset are computed on this machine (`Astro.js`, the solar maths from Omarchy's Elsewhen widget), to within a minute of published tables. Clock times follow the place's own time zone when it was picked here, else this machine's. Nothing is fetched to draw the wave.

## The sun and the moon

The popup shows one at a time; the ☀ and ☾ icons on the right of the place line switch between them (clicking the one showing switches to the other). The choice is kept as `view` on the widget's bar entry in `~/.config/omarchy/shell.json`, `"sun"` (the default) or `"moon"`, and can be set from a terminal too:

```bash
omarchy bar set io.github.0xdegendeveloper.solar-clock view moon
```

Each click on the wave steps through three views, and the line under it changes with them; every open starts on the first.

| Click | Sun wave | Sun line | Moon wave | Moon line |
|---|---|---|---|---|
| 1 | rise and set times | time of day | rise and set times | phase name |
| 2 | how long ago / until | next solar noon | how long ago / until | % lit |
| 3 | each whole day's and night's length (days measured with lines under the horizon, nights plain above it) | how the day and night lengths moved since yesterday | the lunar cycle: full moons at the peaks, new moons in the troughs, dated | time to the next full or new moon |

The time of day is Dawn and Dusk for civil twilight (the sun up to 6° below the horizon, the standard edge of both), Morning and Afternoon either side of solar noon with Noon the hour around it, and the dark between dusk and dawn cut in thirds: Night, Late night, Early morning.

The moon's path is its real height in the sky, crossing the horizon at moonrise and moonset. It is all computed offline (`Moon.js`, Paul Schlyter's lunar orbit with its main perturbations); against the US Naval Observatory, rises and sets land within a few minutes and phases within a quarter hour.

Dragging works on every view: the rise-and-set waves slide by hours, the lunar cycle by weeks.

## Changing the place

It works like Omarchy's Weather: click the pinned place name (or press Return) and type a city. The offline list (Omarchy Elsewhen's `cities.json`, about 75 cities) answers at once; online, Open-Meteo's geocoder adds every other town. Pick one with ↑/↓ and Return, or click it. That runs `omarchy-weather-location --set`, the same command Weather's picker runs, so Weather and Sun always show the same place. ✕, or Return on an empty search, goes back to finding the place automatically.

A city picked here also keeps its time zone (`~/.local/state/omarchy-solar-clock/zone.json`), so its sunrise and sunset show in its own clock time; the offset comes from `date` and this machine's tzdata, offline. A place set from Weather's picker, or found automatically, shows in this machine's zone.

## Location

It reads the same place as Omarchy's Weather widget, `~/.local/state/omarchy/settings/weather.json`, so changing the location in the Weather popup moves the sun too. With no place set it asks `geo.omarchy.org`, as Weather does, every `refreshMinutes`, and keeps the last answer in `~/.local/state/omarchy-solar-clock/location.json` so it starts offline. Middle-click the icon to look again. A name with no coordinates is looked up once with Open-Meteo's geocoder. With `weather.json` holding coordinates, the widget never touches the network.

## Files

- `BarWidget.qml`: the bar icon, following Omarchy's bar-widget contract (`open`, `close`, `opened`).
- `Panel.qml`: location, the Open-Meteo request, timers, and the popup shell.
- `HorizonChart.qml`: a wave crossing the horizon with its labels, for the sun or the moon.
- `MoonPhase.qml`: the moon's phase line.
- `Moon.js`: the moon's position, rises and sets, and phase, offline.
- `Astro.js`: the sun's position and each day's sunrise and sunset, offline.
- `Sun.js`: sunrise/sunset instants in the location's zone, the wave's height, the labels.
- `Location.js`: reading `weather.json`, adapted from `omarchy.weather` (MIT, see `LICENSE`).
- `Places.js`, `cities.json`: city search, offline and online, and zone offsets (`cities.json` is `omarchy.elsewhen`'s, MIT).

## Workarounds

Temporary code to delete when Omarchy fixes the underlying bug.

- **Two clicks to switch popups**: [omacom/omarchy#16648](https://github.com/omacom/omarchy/issues/16648). With a third-party popup open, a click on another bar icon only closed the popup. `Panel.qml` cuts the bar strip out of the popup's click-catching overlay (the `mask:` on `KeyboardPanel`, marked `WORKAROUND`), so a bar click reaches the bar in one go. Trade-offs: clicking empty bar space no longer closes the popup, and it reads `KeyboardPanel`'s private `_barStripSize`. Once #16648 is closed (fixes proposed in #16709 and #15335), delete the `mask:` block and this section. If a future Omarchy renames `_barStripSize`, reading the code suggests the mask would cover the bar again and switching would take two clicks, but that hasn't been tested.

## Settings

`refreshMinutes` on the widget's `shell.json` entry: how often to re-check where you are while no place is set. Default 60, minimum 10.

```bash
node test/sun.js
```
