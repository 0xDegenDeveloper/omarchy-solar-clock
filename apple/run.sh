#!/bin/bash
# Build a release menu bar app, sign it for this Mac, install it, and open it.
set -euo pipefail
cd "$(dirname "$0")"

swift build -c release

APP="Hippie Widgets.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources/engine"
cp .build/release/SolarClock "$APP/Contents/MacOS/SolarClock"
cp Info.plist "$APP/Contents/Info.plist"
cp ../engine/*.js ../engine/cities.json "$APP/Contents/Resources/engine/"

APPEX="$APP/Contents/PlugIns/SolarClockWidget.appex"
mkdir -p "$APPEX/Contents/MacOS" "$APPEX/Contents/Resources/engine"
cp .build/release/SolarClockWidget "$APPEX/Contents/MacOS/SolarClockWidget"
cp WidgetInfo.plist "$APPEX/Contents/Info.plist"
cp ../engine/*.js ../engine/cities.json "$APPEX/Contents/Resources/engine/"
codesign --force --sign - --entitlements Widget.entitlements "$APPEX"
codesign --force --sign - --entitlements App.entitlements "$APP"

# macOS 27 hides a menu bar icon whenever Hidden Bar collapses if the app
# is running from anywhere other than /Applications. ~/Applications does not count.
INSTALLED="/Applications/Hippie Widgets.app"
if pgrep -x SolarClock >/dev/null; then
  killall SolarClock || true
  sleep 0.3
fi
rm -rf "$INSTALLED"
ditto "$APP" "$INSTALLED"
codesign --force --sign - --entitlements Widget.entitlements "$INSTALLED/Contents/PlugIns/SolarClockWidget.appex"
codesign --force --sign - --entitlements App.entitlements "$INSTALLED"
open "$INSTALLED"
