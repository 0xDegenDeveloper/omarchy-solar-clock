# matt.weather

Personal Omarchy bar widget, cloned from `omarchy.weather`.

The bar pill stays the weather icon. Under the forecast, a sine crosses a dotted horizon at sunrise and sunset: above the line is day, below it is night. The peak is halfway through the daylight, the trough halfway through the night. A dot marks now, and the crossings in view are labeled with the clock time and how long ago or how soon. From sunrise onward that view is this morning through tomorrow morning. Before sunrise it is yesterday's sunset through today's sunset.

Times come from the Open-Meteo daily forecast, in the weather location's own zone, shown as 12-hour clock time with AM/PM. The label is recomputed every 30 seconds, so it flips at the event without waiting for the next forecast refresh.

The clone lives at `~/.config/omarchy/plugins/matt.weather` and replaces the stock weather pill. Edits in this directory reload in the shell on save.

## Layout

- `Sun.js` holds the sunrise/sunset math: parsing Open-Meteo's local times, the labels, and the daylight curve.
- `SunChart.qml` is the popup's divider, labels, and wave. It imports `Sun.js` and ticks its own 30-second clock.
- `BarWidget.qml`, `Model.js`, and `Panel.qml` are Omarchy's stock files. `Panel.qml` differs only by the `sunrise,sunset` and `past_days=1` Open-Meteo params and one `SunChart { ... }` after the forecast row. Keep custom code out of them so upstream merges stay clean.

`./sync-upstream.sh` snapshots the installed stock widget onto the `upstream` branch and merges it here. `--check` only reports whether it changed, and `--no-merge` snapshots without merging. See what this clone changes with `git diff upstream`.

```bash
node test/sun.js
```

Omarchy's weather widget is MIT. See `LICENSE`.
