#!/usr/bin/env node
"use strict"

const assert = require("assert")
const Sun = require("../Sun.js")

// Virginia Beach in November is UTC-5. 06:47 local is 11:47 UTC.
const offset = -18000
const report = {
  utc_offset_seconds: offset,
  daily: {
    sunrise: ["2026-11-10T06:47", "2026-11-11T06:48", null],
    sunset: ["2026-11-10T17:02", "2026-11-11T17:01", "2026-11-12T17:00"]
  }
}

const rise = Sun.parseLocationInstant("2026-11-10T06:47", offset)
const set = Sun.parseLocationInstant("2026-11-10T17:02", offset)
assert.strictEqual(new Date(rise).toISOString(), "2026-11-10T11:47:00.000Z")
assert.strictEqual(new Date(set).toISOString(), "2026-11-10T22:02:00.000Z")

assert.strictEqual(Sun.clockFromIso("2026-11-10T00:10"), "12:10 AM")
assert.strictEqual(Sun.clockFromIso("2026-11-10T12:00"), "12:00 PM")
assert.strictEqual(Sun.clockFromIso("2026-11-10T06:47"), "6:47 AM")
assert.strictEqual(Sun.clockFromIso("2026-11-10T17:02"), "5:02 PM")
assert.strictEqual(Sun.sunBarLabel(report, rise - 1), "\u2191 6:47 AM")
assert.strictEqual(Sun.sunBarLabel(report, rise), "\u2193 5:02 PM")
assert.strictEqual(Sun.sunBarLabel(report, set - 1), "\u2193 5:02 PM")
assert.strictEqual(Sun.sunBarLabel(report, set), "\u2191 6:48 AM")

// A day with no sunrise still yields its sunset.
const polar = {
  utc_offset_seconds: 0,
  daily: {
    sunrise: [null, "2026-06-21T00:10"],
    sunset: ["2026-06-20T23:50", "2026-06-21T23:40"]
  }
}
const polarSet = Sun.parseLocationInstant("2026-06-20T23:50", 0)
assert.strictEqual(Sun.sunBarLabel(polar, polarSet - 1000), "\u2193 11:50 PM")
assert.strictEqual(Sun.sunBarLabel(polar, polarSet), "\u2191 12:10 AM")

assert.strictEqual(Sun.sunBarLabel(null, rise), "")
assert.strictEqual(Sun.sunBarLabel({ daily: {} }, rise), "")
assert.strictEqual(Sun.sunBarLabel(report, Sun.parseLocationInstant("2026-11-12T17:00", offset)), "")

assert.strictEqual(Sun.formatSpan(0), "0m")
assert.strictEqual(Sun.formatSpan(42 * 60000), "42m")
assert.strictEqual(Sun.formatSpan(2 * 3600000), "2h")
assert.strictEqual(Sun.formatSpan(7 * 3600000 + 56 * 60000), "7h 56m")
assert.strictEqual(Sun.relativeWhen(0, true), "now")
assert.strictEqual(Sun.relativeWhen(90 * 60000, true), "in 1h 30m")
assert.strictEqual(Sun.relativeWhen(-90 * 60000, false), "1h 30m ago")

// A short November day. The window is today's sunrise through tomorrow's
// sunrise once the sun is up, and yesterday's sunset through today's sunset
// before dawn. The wave crosses zero at each of those events.
const day = {
  utc_offset_seconds: offset,
  daily: {
    sunrise: ["2026-11-09T06:46", "2026-11-10T06:47", "2026-11-11T06:48"],
    sunset: ["2026-11-09T17:03", "2026-11-10T17:02", "2026-11-11T17:01"]
  }
}

function marker(curve, kind, role) {
  return curve.markers.find(function(item) { return item.kind === kind && item.role === role })
}

const afternoon = Sun.parseLocationInstant("2026-11-10T13:00", offset)
const afternoonCurve = Sun.daylightCurve(day, afternoon)
assert.strictEqual(afternoonCurve.phase, "Midday")
assert.strictEqual(afternoonCurve.markers.length, 3)
const afternoonRise = marker(afternoonCurve, "sunrise", "prev")
const afternoonSet = marker(afternoonCurve, "sunset", "next")
assert.strictEqual(afternoonRise.clock, "6:47 AM")
assert.ok(afternoonRise.when.endsWith("ago"))
assert.strictEqual(afternoonSet.clock, "5:02 PM")
assert.ok(afternoonSet.when.startsWith("in "))
const afternoonTomorrow = marker(afternoonCurve, "sunrise", "context")
assert.strictEqual(afternoonTomorrow.clock, "6:48 AM")
assert.ok(afternoonTomorrow.when.startsWith("in "))
// Winter sunset sits left of the chart's middle.
assert.ok(afternoonSet.fraction < 0.5)
assert.ok(afternoonCurve.nowFraction > afternoonRise.fraction)
assert.ok(afternoonCurve.nowFraction < afternoonSet.fraction)
const afternoonPeak = (afternoonRise.fraction + afternoonSet.fraction) / 2
assert.ok(Sun.solarHeight(afternoonCurve, afternoonPeak) > 0.99)
assert.strictEqual(Sun.solarHeight(afternoonCurve, afternoonSet.fraction), 0)
assert.ok(Sun.solarHeight(afternoonCurve, afternoonCurve.nowFraction) > 0)
// Night, past this sunset, is below the horizon.
const afternoonTrough = (afternoonSet.fraction + afternoonTomorrow.fraction) / 2
assert.ok(Sun.solarHeight(afternoonCurve, afternoonTrough) < -0.99)

const evening = Sun.parseLocationInstant("2026-11-10T22:00", offset)
const eveningCurve = Sun.daylightCurve(day, evening)
assert.strictEqual(eveningCurve.phase, "Evening")
const eveningSet = marker(eveningCurve, "sunset", "prev")
const eveningRise = marker(eveningCurve, "sunrise", "next")
assert.strictEqual(eveningSet.clock, "5:02 PM")
assert.ok(eveningSet.when.endsWith("ago"))
assert.strictEqual(eveningRise.clock, "6:48 AM")
assert.ok(eveningRise.when.startsWith("in "))
assert.ok(eveningCurve.nowFraction > eveningSet.fraction)
assert.ok(eveningCurve.nowFraction < eveningRise.fraction)
assert.ok(Sun.solarHeight(eveningCurve, eveningCurve.nowFraction) < 0)
// Every label is just a span: no "tomorrow", "this morning" or "earlier".
assert.strictEqual(marker(eveningCurve, "sunrise", "context").when, "15h 13m ago")
for (const m of eveningCurve.markers.concat(afternoonCurve.markers))
  assert.ok(/^(in \d+[hm]( \d+m)?|\d+[hm]( \d+m)? ago|now)$/.test(m.when), m.when)
for (const m of eveningCurve.markers) assert.strictEqual(m.relation, undefined)

const beforeDawn = Sun.parseLocationInstant("2026-11-10T05:00", offset)
const dawnCurve = Sun.daylightCurve(day, beforeDawn)
assert.strictEqual(dawnCurve.phase, "Almost sunrise")
assert.strictEqual(marker(dawnCurve, "sunset", "prev").clock, "5:03 PM")
assert.strictEqual(marker(dawnCurve, "sunset", "prev").when, "11h 57m ago")
assert.strictEqual(marker(dawnCurve, "sunrise", "next").clock, "6:47 AM")
assert.strictEqual(marker(dawnCurve, "sunset", "context").clock, "5:02 PM")
assert.ok(Sun.solarHeight(dawnCurve, dawnCurve.nowFraction) < 0)
assert.ok(dawnCurve.nowFraction < marker(dawnCurve, "sunrise", "next").fraction)

// A long June day peaks right of center. The horizon crossings still land
// on sunrise and sunset, and the trough is the middle of the short night.
const summer = {
  utc_offset_seconds: offset,
  daily: {
    sunrise: ["2026-06-20T05:40", "2026-06-21T05:40", "2026-06-22T05:41"],
    sunset: ["2026-06-20T20:25", "2026-06-21T20:25", "2026-06-22T20:25"]
  }
}
const summerNow = Sun.parseLocationInstant("2026-06-21T15:00", offset)
const summerCurve = Sun.daylightCurve(summer, summerNow)
const summerSet = marker(summerCurve, "sunset", "next")
const summerRise = marker(summerCurve, "sunrise", "prev")
assert.ok(summerSet.fraction > 0.5)
assert.ok(Sun.solarHeight(summerCurve, (summerRise.fraction + summerSet.fraction) / 2) > 0.99)
assert.strictEqual(summerCurve.phase, "Afternoon")

assert.strictEqual(Sun.solarHeight(null, 0.5), 0)
assert.strictEqual(Sun.daylightCurve(null, afternoon), null)
assert.strictEqual(Sun.daylightCurve({ daily: { sunrise: [null], sunset: [null] } }, afternoon), null)
assert.strictEqual(Sun.daylightCurve({
  utc_offset_seconds: offset,
  daily: { sunrise: ["2026-11-10T06:47"], sunset: ["2026-11-10T17:02"] }
}, afternoon), null)

// Every crossing in view sits inside the padding, never at the card's edge.
for (const curve of [afternoonCurve, eveningCurve, dawnCurve, summerCurve])
  for (const m of curve.markers) assert.ok(m.fraction > 0.1 && m.fraction < 0.9, m.fraction)

assert.strictEqual(Sun.forecastUrl(36.85, -75.98),
  "https://api.open-meteo.com/v1/forecast?latitude=36.85&longitude=-75.98&daily=sunrise,sunset&past_days=1&forecast_days=3&timezone=auto")
assert.strictEqual(Sun.forecastUrl(null, 1), "")
assert.strictEqual(Sun.forecastUrl("x", "y"), "")

const Location = require("../Location.js")
const stored = Location.parseLocationFile('{"name":" Virginia Beach ","latitude":"36.85","longitude":-75.98}')
assert.deepStrictEqual(stored, { name: "Virginia Beach", latitude: 36.85, longitude: -75.98 })
assert.deepStrictEqual(Location.parseLocationFile("not json"), { name: "", latitude: null, longitude: null })
assert.deepStrictEqual(Location.parseLocationFile('{"name":"X","latitude":999,"longitude":0}'), { name: "X", latitude: null, longitude: null })
assert.ok(Location.isAutoLocation(Location.parseLocationFile("")))
assert.ok(!Location.isAutoLocation(stored))
assert.ok(Location.hasCoordinates(stored))
const detected = { name: "Norfolk", latitude: 36.9, longitude: -76.2 }
assert.strictEqual(Location.effectiveLocation(Location.parseLocationFile(""), detected), detected)
assert.strictEqual(Location.effectiveLocation(stored, detected), stored)
assert.ok(Location.geocodeUrl("São Paulo").includes("name=S%C3%A3o%20Paulo&count=1"))
assert.strictEqual(Location.geocodeUrl("  "), "")
assert.deepStrictEqual(Location.parseGeocode('{"results":[{"latitude":-23.5,"longitude":-46.6}]}', "São Paulo"),
  { name: "São Paulo", latitude: -23.5, longitude: -46.6 })
assert.deepStrictEqual(Location.parseGeocode('{}', "Nowhere"), { name: "", latitude: null, longitude: null })

console.log("sun tests ok")
