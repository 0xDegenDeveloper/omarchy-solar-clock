# The icon

`sun.svg` is the drawing. Everything else is made from it:

```bash
tools/update-icon
```

| Made | Used for |
|---|---|
| `icon.svg` | This repo's README and the Omarchy plugin's, which links to it here |
| `icon-180.png` | Phones' bookmarks of the website |
| `icon-512.png` | The Play Store listing, when there is one |
| `ic_launcher_foreground.xml` in the Android app | The launcher, the loading screen and the widget picker |

The [website](https://hippie-widgets.novemberfork.io) keeps a copy, which `tools/update-icon` in its own repo brings up to date. Its link preview, `public/og.png`, is a picture with the icon in it, so that one has to be made again by hand. The Mac app has no icon yet.
