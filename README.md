# matt.sun

A standalone Omarchy bar widget for sunrise and sunset. It sits beside the stock `omarchy.weather` widget instead of replacing it, so Omarchy updates to Weather arrive untouched and nothing here needs syncing.

The bar icon is the sunrise or sunset glyph for whichever comes next; hover for the time and how soon. Click opens the popup, middle-click refetches.

The popup draws a sine crossing a dotted horizon at each sunrise and sunset: above the line is day, below it is night, and a dot marks now. Each crossing is labeled in the two corners the wave leaves empty beside it:

| Crossing | Above the horizon | Below the horizon |
|---|---|---|
| Sunrise | clock time, left of the crossing | `in 3h 5m` / `5h ago`, right |
| Sunset  | clock time, right of the crossing | `in 3h 5m` / `5h ago`, left |

From sunrise onward the view is this morning through tomorrow morning. Before sunrise it is yesterday's sunset through today's sunset. In the popup, Tab or ←/→ steps to the neighbouring bar popup.

## Location

It reads the same place as Omarchy's Weather widget, `~/.local/state/omarchy/settings/weather.json`, so changing the location in the Weather popup moves the sun too. With no place set it asks `geo.omarchy.org`, as Weather does. A name with no coordinates is looked up once with Open-Meteo's geocoder.

## Files

- `BarWidget.qml`: the bar icon, following Omarchy's bar-widget contract (`open`, `close`, `opened`).
- `Panel.qml`: location, the Open-Meteo request, timers, and the popup shell.
- `SunChart.qml`: the wave and its labels.
- `Sun.js`: sunrise/sunset instants in the location's zone, the wave's height, the labels.
- `Location.js`: reading `weather.json`, adapted from `omarchy.weather` (MIT, see `LICENSE`).

## Settings

`refreshMinutes` on the widget's `shell.json` entry, default 60, minimum 10.

```bash
node test/sun.js
```
