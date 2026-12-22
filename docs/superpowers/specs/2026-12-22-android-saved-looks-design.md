# Android: saved looks

## Why

Every Solar Clock widget shares one place, one look, one body (sun or moon) and
one wave view, and a tap on any of them changes them all. The aim is to design
several looks in the app and place any of them anywhere: a see-through sun clock
on the home screen, a solid moon on the lock screen, a second city beside home.

## What it does

- **A look** is a name, a place, what it opens on (sun or moon, and which wave
  view), and the style (background, font, text size, colour, wave, bottom line).
- **The app** shows the looks as a row of chips. The chosen one is previewed and
  edited, and changes are kept as they are made, as today. The preview is what a
  widget opens on: tapping its wave or ☀ ☾ changes the look. Looks can be made
  (a copy of the one showing), renamed and deleted. The last can't be deleted.
- **Placing a widget** opens a list of looks, each drawn as it will appear.
  Backing out doesn't add the widget.
- **A widget stays linked to its look.** Editing the look redraws every widget
  using it. Tapping a widget's wave or ☀ ☾ changes only that widget.
- **Changing a placed widget's look:** the launcher's own edit button where it
  has one. Everywhere, tapping the widget's place opens the app on that widget's
  look, with a button to choose another.
- **Updating the app:** what is set today becomes the first look, "My look".
  Placed widgets use it.

## Details (Claude's calls)

- Changing what a look opens on, or its place, resets its widgets' own taps.
- Deleting a look moves its widgets to the first look. So does any widget
  whose look is missing.
- A new look copies the place too. Names are trimmed, 24 characters at most;
  a blank name is ignored.
- Auto colour still reads the home wallpaper: Android doesn't tell a widget
  what is behind it on the lock screen. White or Black in that look fixes it.

## Not included

Sharing looks between devices, reordering them, a separate lock-screen widget,
and any change to the Mac or Omarchy versions.

## Constraints

- minSdk 26. No new dependencies.
- The app module can't be built on this machine (no ARM Linux aapt2), only on
  GitHub Actions. So everything that decides something lives in `android/core`,
  where tests run locally; `android/app` only draws and wires.

## Approaches

1. **Saved looks, widgets linked (chosen, with a place per look).** Design once,
   place many times; one edit reaches every widget using it.
2. Saved looks copied at placement. Simple, but each placed widget then has to
   be edited by itself.
3. Settings per widget with no saved looks. Every placement means redoing
   the design.
