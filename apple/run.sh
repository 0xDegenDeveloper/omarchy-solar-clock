#!/bin/bash
# Build the menu bar app, sign it for this Mac, and open it.
set -euo pipefail
cd "$(dirname "$0")"

swift build

APP="Solar Clock.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources/engine"
cp .build/debug/SolarClock "$APP/Contents/MacOS/SolarClock"
cp Info.plist "$APP/Contents/Info.plist"
cp ../engine/*.js ../engine/cities.json "$APP/Contents/Resources/engine/"
codesign --force --sign - "$APP"

if pgrep -x SolarClock >/dev/null; then
  killall SolarClock || true
  sleep 0.3
fi
open "$APP"
