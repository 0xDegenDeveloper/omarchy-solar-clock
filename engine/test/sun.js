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
assert.strictEqual(afternoonCurve.markers.length, 3)
const afternoonRise = marker(afternoonCurve, "sunrise", "prev")
const afternoonSet = marker(afternoonCurve, "sunset", "next")
assert.strictEqual(afternoonRise.clock, "6:47 AM")
assert.strictEqual(afternoonSet.clock, "5:02 PM")
const afternoonTomorrow = marker(afternoonCurve, "sunrise", "context")
assert.strictEqual(afternoonTomorrow.clock, "6:48 AM")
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
const eveningSet = marker(eveningCurve, "sunset", "prev")
const eveningRise = marker(eveningCurve, "sunrise", "next")
assert.strictEqual(eveningSet.clock, "5:02 PM")
assert.strictEqual(eveningRise.clock, "6:48 AM")
assert.ok(eveningCurve.nowFraction > eveningSet.fraction)
assert.ok(eveningCurve.nowFraction < eveningRise.fraction)
assert.ok(Sun.solarHeight(eveningCurve, eveningCurve.nowFraction) < 0)
// Each crossing has its clock time, and how long ago or until for the
// chart's other view: just a span, no "tomorrow" or "this morning".
assert.strictEqual(marker(eveningCurve, "sunrise", "context").clock, "6:47 AM")
assert.strictEqual(marker(eveningCurve, "sunrise", "context").when, "15h 13m ago")
assert.strictEqual(marker(eveningCurve, "sunset", "prev").when, "4h 58m ago")
assert.strictEqual(marker(eveningCurve, "sunrise", "next").when, "in 8h 48m")
for (const m of eveningCurve.markers) assert.deepStrictEqual(Object.keys(m).sort(), ["clock", "fraction", "kind", "role", "when"])

const beforeDawn = Sun.parseLocationInstant("2026-11-10T05:00", offset)
const dawnCurve = Sun.daylightCurve(day, beforeDawn)
assert.strictEqual(marker(dawnCurve, "sunset", "prev").clock, "5:03 PM")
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

// Independent half-sines crease at the horizon: each lobe's slope is π over
// its own length, so a short night meets a long day at a corner. The lobes
// share one tangent, stay on their own side, and still arch once to the
// middle of the day and of the night. A 12-hour day stays a plain sine.
function horizonSlopes(curve, fraction) {
  const minute = 60000 / (curve.windowEnd - curve.windowStart)
  const at = Sun.solarHeight(curve, fraction)
  return [
    (at - Sun.solarHeight(curve, fraction - minute)) / minute,
    (Sun.solarHeight(curve, fraction + minute) - at) / minute
  ]
}
function slopesAgree(curve, fraction) {
  const [approach, leave] = horizonSlopes(curve, fraction)
  const scale = Math.max(Math.abs(approach), Math.abs(leave))
  assert.ok(scale > 0, "flat horizon at " + fraction)
  assert.ok(Math.abs(approach - leave) / scale < 0.02, approach + " vs " + leave)
}
slopesAgree(summerCurve, summerRise.fraction)
slopesAgree(summerCurve, summerSet.fraction)
const summerTomorrow = marker(summerCurve, "sunrise", "context")
function oneArch(curve, from, to, sign) {
  const mid = (from + to) / 2
  let previous = 0
  for (let i = 0; i <= 24; i++) {
    const fraction = from + (to - from) * i / 24
    const height = Sun.solarHeight(curve, fraction) * sign
    assert.ok(height >= -1e-6, height + " crossed the horizon at " + fraction)
    assert.ok(height <= 1 + 1e-6, height)
    if (fraction <= mid) assert.ok(height + 1e-9 >= previous, "rose backwards at " + fraction)
    else assert.ok(height <= previous + 1e-9, "fell backwards at " + fraction)
    previous = height
  }
  assert.ok(Sun.solarHeight(curve, mid) * sign > 0.99)
}
oneArch(summerCurve, summerRise.fraction, summerSet.fraction, 1)
oneArch(summerCurve, summerSet.fraction, summerTomorrow.fraction, -1)

const equinox = {
  utc_offset_seconds: offset,
  daily: {
    sunrise: ["2026-03-20T06:00", "2026-03-21T06:00", "2026-03-22T06:00"],
    sunset: ["2026-03-20T18:00", "2026-03-21T18:00", "2026-03-22T18:00"]
  }
}
const equinoxCurve = Sun.daylightCurve(equinox, Sun.parseLocationInstant("2026-03-21T12:00", offset))
const equinoxRise = marker(equinoxCurve, "sunrise", "prev")
const equinoxSet = marker(equinoxCurve, "sunset", "next")
const equinoxDay = equinoxSet.fraction - equinoxRise.fraction
for (const u of [0.25, 0.5, 0.75]) {
  const height = Sun.solarHeight(equinoxCurve, equinoxRise.fraction + equinoxDay * u)
  assert.ok(Math.abs(height - Math.sin(Math.PI * u)) < 1e-6, height + " vs sine at " + u)
}

const arctic = {
  utc_offset_seconds: offset,
  daily: {
    sunrise: ["2026-06-20T01:00", "2026-06-21T01:00", "2026-06-22T01:00"],
    sunset: ["2026-06-20T23:00", "2026-06-21T23:00", "2026-06-22T23:00"]
  }
}
const arcticCurve = Sun.daylightCurve(arctic, Sun.parseLocationInstant("2026-06-21T12:00", offset))
const arcticRise = marker(arcticCurve, "sunrise", "prev")
const arcticSet = marker(arcticCurve, "sunset", "next")
const arcticTomorrow = marker(arcticCurve, "sunrise", "context")
slopesAgree(arcticCurve, arcticRise.fraction)
slopesAgree(arcticCurve, arcticSet.fraction)
oneArch(arcticCurve, arcticRise.fraction, arcticSet.fraction, 1)
oneArch(arcticCurve, arcticSet.fraction, arcticTomorrow.fraction, -1)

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

// Offline sunrise and sunset. Virginia Beach on 2026-11-29 (UTC-5): published
// tables and Open-Meteo give 06:56 and 16:48.
const Astro = require("../Astro.js")
const vbNow = Date.parse("2026-11-29T20:00:00Z")
const vb = Astro.localReport(36.85293, -75.97799, vbNow, -18000)
assert.strictEqual(vb.utc_offset_seconds, -18000)
assert.strictEqual(vb.daily.time[0], "2026-11-22")
assert.strictEqual(vb.daily.time[vb.daily.time.length - 1], "2026-12-06")
assert.deepStrictEqual(vb.daily.time.slice(3, 12), ["2026-11-25", "2026-11-26", "2026-11-27", "2026-11-28", "2026-11-29", "2026-11-30", "2026-12-01", "2026-12-02", "2026-12-03"])
function minutes(iso) { const [h, m] = iso.slice(11).split(":"); return +h * 60 + +m }
const tables = { sunrise: ["06:52", "06:53", "06:54", "06:55", "06:56", "06:57", "06:58", "06:59", "07:00"], sunset: ["16:50", "16:49", "16:49", "16:48", "16:48", "16:47", "16:47", "16:47", "16:47"] }
for (const kind of ["sunrise", "sunset"])
  vb.daily[kind].slice(3, 12).forEach(function(iso, i) {
    assert.ok(Math.abs(minutes(iso) - minutes("xxxxxxxxxxx" + tables[kind][i])) <= 2, kind + " " + iso)
  })
// The local report drives the wave exactly as the forecast did.
const vbEvening = Date.parse("2026-11-29T23:30:00Z")  // 6:30 PM local
const vbCurve = Sun.daylightCurve(vb, vbEvening)
assert.strictEqual(marker(vbCurve, "sunset", "prev").clock, "4:48 PM")
assert.ok(marker(vbCurve, "sunrise", "next").clock.startsWith("6:5"))
// A June day in Tromsø has no sunset; a December day there has no sunrise.
const tromsoSummer = Astro.localReport(69.65, 18.96, Date.parse("2026-06-21T12:00:00Z"), 7200)
assert.ok(tromsoSummer.daily.sunrise.every(function(v) { return v === null }))
const tromsoWinter = Astro.localReport(69.65, 18.96, Date.parse("2026-12-21T12:00:00Z"), 3600)
assert.ok(tromsoWinter.daily.sunset.every(function(v) { return v === null }))
assert.strictEqual(Sun.daylightCurve(tromsoWinter, Date.parse("2026-12-21T12:00:00Z")), null)
// No place, no report.
assert.strictEqual(Astro.localReport(null, null, vbNow), null)
assert.strictEqual(Astro.localReport(95, 0, vbNow), null)

// Places: offline city search, the geocoder's rows, zone offsets.
const Places = require("../Places.js")
const fs = require("fs")
const cities = Places.parseCities(fs.readFileSync(__dirname + "/../cities.json", "utf8"))
assert.ok(cities.length > 700)
// Every row is a good one, and no two can be mistaken for each other.
assert.strictEqual(cities.length, JSON.parse(fs.readFileSync(__dirname + "/../cities.json", "utf8")).length)
assert.strictEqual(new Set(cities.map(function(c) { return c.name + "|" + c.zone })).size, cities.length)
for (const c of cities) new Intl.DateTimeFormat("en", { timeZone: c.zone })
// Names can be typed on any keyboard.
for (const c of cities) assert.ok(/^[A-Za-z' -]+$/.test(c.name), c.name)
// Bigger first, and zones people know by another name than their towns'.
assert.strictEqual(Places.searchCities(cities, "san")[0].name, "Santiago")
assert.strictEqual(Places.searchCities(cities, "sydney")[0].zone, "Australia/Sydney")
assert.strictEqual(Places.searchCities(cities, "new york")[0].name, "New York City")
assert.deepStrictEqual(Places.searchCities(cities, "zurich").map(function(c) { return c.zone }), ["Europe/Zurich"])
assert.deepStrictEqual(Places.searchCities(cities, "Kiritimati").map(function(c) { return c.zone }), ["Pacific/Kiritimati"])
assert.deepStrictEqual(Places.searchCities(cities, "fiji").map(function(c) { return c.zone }), ["Pacific/Fiji"])
assert.deepStrictEqual(Places.searchCities(cities, "zzz"), [])
const tokyo = Places.searchCities(cities, "tok")[0]
assert.deepStrictEqual([tokyo.name, tokyo.zone], ["Tokyo", "Asia/Tokyo"])
assert.ok(Places.searchCities(cities, "PARIS").some(function(p) { return p.name === "Paris" }))
assert.deepStrictEqual(Places.searchCities(cities, ""), [])
assert.ok(Places.searchCities(cities, "a").length <= 6)
assert.deepStrictEqual(Places.parseCities('[["X","bad zone;rm",1,2,1],["Y","Etc/UTC",999,0,1],"junk"]'), [])
const geo = Places.parseGeocode(JSON.stringify({ results: [
  { name: "Kyoto", latitude: 35.02, longitude: 135.75, timezone: "Asia/Tokyo", admin1: "Kyoto", country: "Japan" },
  { name: "Tokyo", latitude: 35.69, longitude: 139.69, timezone: "Asia/Tokyo", admin1: "Tokyo", country: "Japan" },
  { name: "Evil", latitude: 1, longitude: 1, timezone: "$(reboot)" }
] }))
assert.deepStrictEqual(geo.map(function(p) { return [p.name, p.description] }), [["Kyoto", "Japan"], ["Tokyo", "Japan"]])
assert.deepStrictEqual(Places.parseGeocode("offline"), [])
for (const odd of ["", "{}", "null", '{"results":"x"}', '{"results":[null,7,{}]}', undefined]) assert.deepStrictEqual(Places.parseGeocode(odd), [], odd)
assert.strictEqual(Places.parseGeocode('{"results":[{"name":"Portland","latitude":43.66,"longitude":-70.26,"timezone":"America/New_York","admin1":"Maine","country":"United States"}]}')[0].description, "Maine, United States")
assert.deepStrictEqual(Places.parseCities(""), [])
// The geocoder's Tokyo is the offline one, so it is listed once.
assert.deepStrictEqual(Places.merge([tokyo], geo).map(function(p) { return p.name }), ["Tokyo", "Kyoto"])
assert.ok(Places.geocodeUrl("São Paulo").includes("name=S%C3%A3o%20Paulo"))
assert.strictEqual(Places.geocodeUrl("x"), "")
assert.deepStrictEqual(Places.offsetCommand("Asia/Tokyo"), ["env", "TZ=Asia/Tokyo", "date", "+%z"])
assert.deepStrictEqual(Places.offsetCommand("Asia/Tokyo; rm -rf ~"), [])
assert.strictEqual(Places.parseOffset("+0900\n"), 32400)
assert.strictEqual(Places.parseOffset("-0330"), -12600)
assert.strictEqual(Places.parseOffset("-0000"), 0)
assert.strictEqual(Places.parseOffset("junk"), null)
assert.strictEqual(Places.parseOffset("+09:00"), null)
for (const zone of ["UTC", "Etc/GMT+5", "America/Port-au-Prince", "America/Argentina/Buenos_Aires"]) assert.strictEqual(Places.offsetCommand(zone).length, 4, zone)
for (const zone of ["", "/etc/passwd", "../x", "-x", "A//B", "A/"]) assert.deepStrictEqual(Places.offsetCommand(zone), [], zone)
// A picked place's day, in its own clock time: Tokyo on the 2026 winter solstice.
const tokyoDay = Astro.localReport(tokyo.latitude, tokyo.longitude, Date.parse("2026-12-21T03:00:00Z"), 32400)
const solstice = tokyoDay.daily.time.indexOf("2026-12-21")
assert.ok(/T06:[45]\d$/.test(tokyoDay.daily.sunrise[solstice]), tokyoDay.daily.sunrise[solstice])
assert.ok(/T16:[23]\d$/.test(tokyoDay.daily.sunset[solstice]), tokyoDay.daily.sunset[solstice])

// The bar icon's hover text.
assert.strictEqual(Sun.tooltip(Sun.upcomingSunEvent(report, rise - 3 * 3600000 - 5 * 60000), rise - 3 * 3600000 - 5 * 60000), "Sunrise @ 6:47 AM, 3h 05m")
assert.strictEqual(Sun.tooltip(Sun.upcomingSunEvent(report, set - 42 * 60000), set - 42 * 60000), "Sunset @ 5:02 PM, 0h 42m")
assert.strictEqual(Sun.tooltip(null, rise), "")
assert.strictEqual(Sun.tooltip({ kind: "sunset", clock: "4:48 PM", at: 13 * 3600000 + 2 * 60000 }, 0), "Sunset @ 4:48 PM, 13h 02m")
assert.strictEqual(Sun.tooltip(Sun.upcomingSunEvent(report, set - 14 * 3600000), set - 14 * 3600000), "Sunrise @ 6:47 AM, 3h 45m")

// Dragging slides the window; now, and the spans, stay put.
const still = Sun.daylightCurve(vb, vbEvening)
const back = Sun.daylightCurve(vb, vbEvening, -6 * 3600000)
assert.strictEqual(back.windowStart, still.windowStart - 6 * 3600000)
assert.ok(back.nowFraction > still.nowFraction)
assert.strictEqual(marker(back, "sunset", "prev").when, marker(still, "sunset", "prev").when)
// A drag reaches a chart width and a bit either way; far back, now has left
// the view and earlier crossings have come in.
const chartSpan = still.windowEnd - still.windowStart
const reach = chartSpan * Sun.SCRUB_REACH
const farBack = Sun.daylightCurve(vb, vbEvening, -reach)
assert.ok(farBack.nowFraction > 1)
assert.ok(farBack.markers.some(function(m) { return m.when.endsWith("ago") && m.kind === "sunset" && m.role === "context" }))
assert.ok(farBack.markers.length >= 2)
for (const m of farBack.markers) assert.ok(Math.abs(Sun.solarHeight(farBack, m.fraction)) < 1e-6)
// The drag stops at the limit, and the wave is still whole out there: every
// point of the window has a crossing on each side in the report.
assert.deepStrictEqual(Sun.daylightCurve(vb, vbEvening, -(reach + chartSpan)).windowStart, farBack.windowStart)
const farAhead = Sun.daylightCurve(vb, vbEvening, reach)
assert.ok(farAhead.nowFraction < 0)
for (const curve of [farBack, farAhead])
  for (const f of [0, 0.25, 0.5, 0.75, 1]) {
    const t = curve.windowStart + f * (curve.windowEnd - curve.windowStart)
    assert.ok(curve.events.some(function(e) { return e.at <= t }) && curve.events.some(function(e) { return e.at > t }), "edge at " + f)
  }

// The moon, against the US Naval Observatory for Washington DC (UTC-5).
const Moon = require("../Moon.js")
function localHm(ms) { return new Date(ms - 5 * 3600000).toISOString().slice(11, 16) }
function minutesApart(a, b) { const [ah, am] = a.split(":"), [bh, bm] = b.split(":"); return Math.abs((+ah * 60 + +am) - (+bh * 60 + +bm)) }
const usno = {
  "2026-11-30": [["moonset", "12:16"], ["moonrise", "23:42"]],
  "2026-12-03": [["moonrise", "01:54"], ["moonset", "13:29"]],
  "2026-12-08": [["moonrise", "07:09"], ["moonset", "16:12"]],
  "2026-12-15": [["moonrise", "11:27"], ["moonset", "23:01"]]
}
for (const day of Object.keys(usno)) {
  const midnight = Date.parse(day + "T05:00:00Z")
  const events = Moon.moonEvents(38.89, -77.03, midnight, midnight + 86400000)
  assert.deepStrictEqual(events.map(function(e) { return e.kind }), usno[day].map(function(e) { return e[0] }), day)
  events.forEach(function(e, i) { assert.ok(minutesApart(localHm(e.at), usno[day][i][1]) <= 3, day + " " + e.kind + " " + localHm(e.at)) })
}
// Lit fraction (USNO: 56%, 25%, 0%, 35%).
const lit = [["2026-11-30", 56], ["2026-12-03", 25], ["2026-12-08", 0], ["2026-12-15", 35]]
for (const [day, percent] of lit) {
  const p = Moon.phase(Date.parse(day + "T17:00:00Z"))
  assert.ok(Math.abs(p.illumination * 100 - percent) <= 2, day + " " + p.illumination)
}
// Principal phases within a quarter hour of USNO's.
const phases = [[0.5, "2026-11-24T14:53Z"], [0.75, "2026-12-01T06:08Z"], [0, "2026-12-09T00:52Z"], [0.25, "2026-12-17T05:42Z"], [0.5, "2026-12-24T01:28Z"]]
for (const [target, iso] of phases) {
  const at = Date.parse(iso.replace("Z", ":00Z"))
  assert.ok(Math.abs(Moon.nextPhase(at - 3 * 86400000, target) - at) <= 15 * 60000, iso)
}
// The moon wave shares a window and crosses the horizon at its events.
const mWindowStart = Date.parse("2026-11-30T05:00:00Z"), mWindowEnd = mWindowStart + 33 * 3600000
const mEvents = Moon.moonEvents(38.89, -77.03, mWindowStart - 86400000, mWindowEnd + 86400000)
const mCurve = Moon.moonCurve(38.89, -77.03, mEvents, mWindowStart, mWindowEnd, mWindowStart + 15 * 3600000,
  function(ms) { return localHm(ms) }, function(ms) { return "x" })
assert.ok(mCurve.markers.length >= 2)
for (const m of mCurve.markers) assert.ok(Math.abs(Moon.sampledHeight(mCurve, m.fraction)) < 0.05, m.kind + " " + m.fraction)
assert.ok(mCurve.samples.every(function(h) { return h >= -1 && h <= 1 }))
assert.strictEqual(Moon.moonCurve(null, null, [], 0, 1, 0), null)

// The sun's line: the next solar noon and that day's daylight.
assert.strictEqual(Sun.clockFromMs(Date.parse("2026-11-29T16:52:00Z"), -18000), "11:52 AM")
assert.strictEqual(Sun.formatDuration(64000), "1m 4s")
assert.strictEqual(Sun.formatDuration(52000), "52s")
assert.strictEqual(Sun.formatDuration(60000), "1m")
assert.strictEqual(Sun.formatDuration((9 * 60 + 52) * 60000), "9h 52m")
const morning = Date.parse("2026-11-29T14:00:00Z")   // 9 AM local
const noonAhead = Astro.nextNoon(36.85293, -75.97799, morning, -18000)
assert.strictEqual(noonAhead.tomorrow, false)
// Late November loses about a minute of daylight a day, to the second.
assert.ok(noonAhead.changeMs < -50000 && noonAhead.changeMs > -80000, noonAhead.changeMs)
assert.ok(/^Solar noon today 11:5\d AM$/.test(Sun.noonLine(noonAhead.noonMs, morning, -18000, "Solar")), Sun.noonLine(noonAhead.noonMs, morning, -18000, "Solar"))
assert.ok(/^Day 1m \d+s shorter than yesterday$/.test(Sun.changeLine(noonAhead)), Sun.changeLine(noonAhead))
// After noon, it is tomorrow's.
const noonLater = Astro.nextNoon(36.85293, -75.97799, vbEvening, -18000)
assert.ok(Sun.noonLine(noonLater.noonMs, vbEvening, -18000, "Solar").startsWith("Solar noon tomorrow 11:5"))
// A Tromsø winter has no sunrise or sunset to go on.
assert.strictEqual(Astro.nextNoon(69.65, 18.96, Date.parse("2026-12-21T12:00:00Z"), 3600), null)
assert.strictEqual(Sun.noonLine(null, 0, 0), "")
assert.strictEqual(Sun.changeLine(null), "")
assert.strictEqual(Sun.changeLine({ changeMs: 200 }), "Day as long as yesterday")
assert.strictEqual(Sun.changeLine({ changeMs: 64000 }), "Day 1m 4s longer than yesterday")

// The three views' pieces.
// Whole days and nights in the window, with their lengths.
const secs = Sun.sections(still)
assert.deepStrictEqual(secs.map(function(x) { return x.day }), [true, false])
assert.ok(/^9h 5\dm$/.test(secs[0].text) && /^14h 0\dm$|^14h 1\dm$/.test(secs[1].text), JSON.stringify(secs))
assert.ok(secs[0].b === secs[1].a && secs[0].a > 0 && secs[1].b < 1)
assert.deepStrictEqual(Sun.sections(null), [])
// The lunar cycle: the full and new moons around now, dated, peaks and troughs.
const months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
function dated(ms) { const d = new Date(ms - 5 * 3600000); return months[d.getUTCMonth()] + " " + d.getUTCDate() }
const cycleNow = Date.parse("2026-11-30T23:00:00Z")
const principal = Moon.principalPhases(cycleNow - 60 * 86400000, cycleNow + 60 * 86400000)
assert.ok(principal.length >= 7)
const cycle = Moon.cycleCurve(cycleNow, 0, principal, dated)
assert.deepStrictEqual(cycle.markers.map(function(m) { return [m.text, m.place] }), [["Nov 24", "peak"], ["Dec 8", "trough"]])
assert.ok(Math.abs(cycle.nowFraction - 0.5) < 1e-9)
assert.ok(Moon.sampledHeight(cycle, cycle.markers[0].fraction) > 0.99)
assert.ok(Moon.sampledHeight(cycle, cycle.markers[1].fraction) < -0.99)
// Dragged a month on, the next pair comes in.
const later = Moon.cycleCurve(cycleNow, Moon.SYNODIC_MS, principal, dated)
// 01:28 UTC Dec 24 is 8:28 PM Dec 23 in UTC-5.
assert.deepStrictEqual(later.markers.map(function(m) { return m.text }), ["Dec 23", "Jan 7"])
assert.strictEqual(Moon.until(8.3 * 86400000), "8 days")
assert.strictEqual(Moon.until(1.2 * 86400000), "1d 4h")
assert.strictEqual(Moon.until(5.3 * 3600000), "5h 18m")
assert.strictEqual(Moon.until(12 * 60000), "12m")

// Lunar noon: the moon crossing the meridian, at its highest. Checked
// against the model itself (not yet against an almanac): it lands at the
// altitude's peak, between the moonrise and moonset around it, near their
// middle.
const transit = Moon.nextTransit(Date.parse("2026-11-30T23:00:00Z"), 38.89, -77.03)
let peakAt = 0, peakAlt = -99
for (let x = transit - 3 * 3600000; x <= transit + 3 * 3600000; x += 60000) {
  const alt = Moon.moonAltitude(x, 38.89, -77.03).alt
  if (alt > peakAlt) { peakAlt = alt; peakAt = x }
}
assert.ok(Math.abs(peakAt - transit) <= 10 * 60000, "peak " + new Date(peakAt).toISOString() + " transit " + new Date(transit).toISOString())
const span = Moon.moonEvents(38.89, -77.03, Date.parse("2026-11-30T23:00:00Z"), Date.parse("2026-12-02T00:00:00Z"))
const up = span.find(function(e) { return e.kind === "moonrise" }), down = span.find(function(e) { return e.kind === "moonset" && e.at > up.at })
assert.ok(transit > up.at && transit < down.at)
assert.ok(Math.abs(transit - (up.at + down.at) / 2) <= 45 * 60000)
assert.strictEqual(Sun.noonLine(transit, Date.parse("2026-11-30T23:00:00Z"), -18000, "Lunar"), "Lunar noon tomorrow " + Sun.clockFromMs(transit, -18000))
assert.strictEqual(Moon.nextTransit(0, null, null), null)
assert.strictEqual(Sun.dayWord(Date.parse("2026-11-30T04:00:00Z"), Date.parse("2026-11-30T23:00:00Z"), -18000), "yesterday")

// View 1's line, plain and alternate, and the cycle view's line.
const at7 = Date.parse("2026-12-01T00:08:00Z")                      // 7:08 PM Nov 30, UTC-5
const noonTomorrow = Date.parse("2026-12-01T16:53:00Z")             // 11:53 AM Dec 1
assert.strictEqual(Sun.nowLine("Solar", noonTomorrow, at7, -18000, false), "7:08 PM now \u00b7 Solar noon tomorrow 11:53 AM")
assert.strictEqual(Sun.nowLine("Solar", noonTomorrow, at7, -18000, true), "7:08 PM now \u00b7 Solar noon in 16h 45m")
assert.strictEqual(Sun.nowLine("Lunar", Date.parse("2026-12-01T11:13:00Z"), at7, -18000, true), "7:08 PM now \u00b7 Lunar noon in 11h 5m")
assert.strictEqual(Sun.nowLine("Lunar", null, at7, -18000, false), "7:08 PM now")
assert.strictEqual(Moon.cycleLine(0.531, [{ kind: "full", at: at7 - 86400000 }, { kind: "new", at: at7 + 8.2 * 86400000 }], at7), "53% \u00b7 8 days until new moon")
assert.strictEqual(Moon.cycleLine(0.98, [{ kind: "full", at: at7 + 5 * 3600000 }], at7), "98% \u00b7 5h 0m until full moon")
assert.strictEqual(Moon.cycleLine(0.5, [], at7), "50%")

console.log("sun tests ok")
