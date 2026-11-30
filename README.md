# matt.sun

A standalone Omarchy bar widget for sunrise and sunset. It sits beside the stock `omarchy.weather` widget instead of replacing it, so Omarchy updates to Weather arrive untouched and nothing here needs syncing.

The bar icon is the sunrise or sunset glyph for whichever comes next; hover for the time and how soon. Click opens the popup, middle-click refetches.

The popup draws a sine crossing a dotted horizon at each sunrise and sunset: above the line is day, below it is night, and a dot marks now. Each crossing's clock time sits just above the horizon on the side the wave leaves empty: left of a sunrise, right of a sunset. How long until the next one is in the bar icon's tooltip.

From sunrise onward the view is this morning through tomorrow morning. Before sunrise it is yesterday's sunset through today's sunset. In the popup, Tab or ←/→ steps to the neighbouring bar popup.

## Offline

Sunrise and sunset are computed on this machine (`Astro.js`, the solar maths from Omarchy's Elsewhen widget), to within a minute of published tables. Clock times are in this machine's time zone. Nothing is fetched to draw the wave.

## Location

It reads the same place as Omarchy's Weather widget, `~/.local/state/omarchy/settings/weather.json`, so changing the location in the Weather popup moves the sun too. With no place set it asks `geo.omarchy.org`, as Weather does, every `refreshMinutes`, and keeps the last answer in `~/.local/state/matt.sun/location.json` so it starts offline. Middle-click the icon to look again. A name with no coordinates is looked up once with Open-Meteo's geocoder. With `weather.json` holding coordinates, the widget never touches the network.

## Files

- `BarWidget.qml`: the bar icon, following Omarchy's bar-widget contract (`open`, `close`, `opened`).
- `Panel.qml`: location, the Open-Meteo request, timers, and the popup shell.
- `SunChart.qml`: the wave and its labels.
- `Astro.js`: the sun's position and each day's sunrise and sunset, offline.
- `Sun.js`: sunrise/sunset instants in the location's zone, the wave's height, the labels.
- `Location.js`: reading `weather.json`, adapted from `omarchy.weather` (MIT, see `LICENSE`).

## Settings

`refreshMinutes` on the widget's `shell.json` entry: how often to re-check where you are while no place is set. Default 60, minimum 10.

```bash
node test/sun.js
```
