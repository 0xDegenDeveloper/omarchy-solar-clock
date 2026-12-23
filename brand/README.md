# The icon

`icons/` has the drawings. Everything else is made from them:

```bash
tools/update-icon
```

| Drawing | What it is |
|---|---|
| `sunset_bare.svg` | **The default**, used wherever nobody can choose. The Sunset theme's colors in the glasses |
| `sunrise_bare.svg`, `sunset_van_bare.svg` | The same with the Sunrise and Sunset Van themes' colors |
| `moon_*.svg`, `flower_*.svg` | A moon and a flower, in the Sunset and Sunrise glasses |
| `sun_plain.svg`, `moon_plain.svg`, `flower_plain.svg` | No glasses, and no face to put them on |
| `sunset.svg` | The first of these again, with a headband |
| `sunrise.svg` | The Sunrise theme's colors in the glasses |
| `sunset_van.svg` | The Sunset Van theme's colors in the glasses |
| `classic.svg` | The first icon: dark glasses |

`stripes.svg` goes in front of a drawing to make the versions coming up over the stripes. `DEFAULT` in `tools/update-icon` says which drawing is the default.

| Made from the default | Used for |
|---|---|
| `sun.svg` | The website, which copies it |
| `icon.svg` | This repo's README and the Omarchy plugin's, which links to it here |
| `icon-180.png` | Phones' bookmarks of the website |
| `icon-512.png` | Anywhere that wants a picture with round corners |
| `store/pictures/icon-512.png` | The Play Store listing, square since Google rounds it |
| `ic_launcher_foreground.xml` in the Android app | The launcher, the loading screen and the widget picker |

| Made from each drawing | Used for |
|---|---|
| `made/<name>.svg`, `made/<name>-stripes.svg` | Showing the choices outside the app |
| `ic_launcher_<name>`, `ic_launcher_<name>_stripes` in the Android app | App icons to choose from. Classic has no stripes version |
| `dot_<name>` in the Android app | The dot on the wave: a sun, a moon or a flower, as the view has it. No margin, so it can be drawn at the size wanted |

The [website](https://hippie-widgets.novemberfork.io) keeps a copy, which `tools/update-icon` in its own repo brings up to date. Its link preview, `public/og.png`, is a picture with the icon in it, so that one has to be made again by hand. So does `store/pictures/feature.png`. The Mac app has no icon yet.

`drafts/` has the ideas from the first two rounds that nothing uses.
