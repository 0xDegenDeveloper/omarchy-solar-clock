#!/usr/bin/env node
"use strict"

// Clock changes, a place read in some other zone, and the days the sun
// doesn't rise or doesn't set.

const assert = require("assert")
const Astro = require("../Astro.js")
const Sun = require("../Sun.js")
const Moon = require("../Moon.js")
const HOUR = 3600000, DAY = 24 * HOUR
const utc = (s) => Date.parse(s + "Z")

// A place read in a zone far from its own still has a wave with now on it:
// New York in New York's, London's, Tokyo's and Kiritimati's.
for (const offset of [-5, 0, 9, 14]) for (let now = utc("2026-01-01T00:00"); now < utc("2027-01-01T00:00"); now += 7 * HOUR) {
  const curve = Sun.daylightCurve(Astro.localReport(40.7, -74, now, offset * 3600), now, 0)
  assert.ok(curve && curve.nowFraction > 0 && curve.nowFraction < 1, `no wave at ${offset} on ${new Date(now).toISOString()}`)
}

// New York, the evening before the clocks go forward at 07:00 UTC.
const eve = utc("2026-03-07T23:00")
const spring = Sun.offsetSchedule(-18000, utc("2026-03-08T07:00"), -14400)
assert.strictEqual(spring(eve), -18000)
assert.strictEqual(spring(utc("2026-03-08T06:59")), -18000)
assert.strictEqual(spring(utc("2026-03-08T07:00")), -14400)
// More than one change, and none.
const year = Sun.offsetSchedule(-18000, 1000, -14400, 2000, -18000)
assert.deepStrictEqual([0, 1000, 2000].map(year), [-18000, -14400, -18000])
assert.strictEqual(Sun.offsetSchedule(20700)(eve), 20700)

const NY = [40.7, -74]
const report = Astro.localReport(...NY, eve, spring)
const plain = Astro.localReport(...NY, eve, -18000)
const next = (r) => Sun.daylightCurve(r, eve, 0).markers.filter((m) => m.kind === "sunrise").pop().clock
// JPL has the sun at -0.832 degrees at 6:18:51.
assert.strictEqual(next(plain), "6:19 AM", "one offset, as before")
assert.strictEqual(next(report), "7:19 AM")
// Sunset today is before the change.
assert.strictEqual(Sun.daylightCurve(report, eve, 0).markers.find((m) => m.kind === "sunset").clock,
  Sun.daylightCurve(plain, eve, 0).markers.find((m) => m.kind === "sunset").clock)
const night = utc("2026-03-08T00:00")
assert.strictEqual(Sun.upcomingSunEvent(report, night).clock, "7:19 AM")
assert.strictEqual(Sun.sunBarLabel(report, night), "\u2191 7:19 AM")
assert.ok(Sun.tooltip(Sun.upcomingSunEvent(report, night), night).startsWith("Sunrise @ 7:19 AM"))
// Only the labels move: not one instant does.
assert.deepStrictEqual(Sun.sunTimeline(report).map((e) => e.at), Sun.sunTimeline(plain).map((e) => e.at))

const noon = Astro.nextNoon(...NY, eve, spring)
assert.deepStrictEqual(noon, Astro.nextNoon(...NY, eve, -18000))
assert.strictEqual(Sun.nowLine("Solar", noon.noonMs, eve, spring, false), "6:00 PM now \u00b7 Solar noon tomorrow 1:06 PM")
assert.strictEqual(Sun.noonLine(noon.noonMs, eve, -18000), "Solar noon tomorrow 12:06 PM")
assert.strictEqual(Sun.clockFromMs(noon.noonMs, spring), "1:06 PM")
// Which day it is goes by the offset of each instant too: 04:30 UTC on the
// 9th is still the 8th at -5 hours, but 00:30 on the 9th at -4.
assert.strictEqual(Sun.dayWord(utc("2026-03-09T04:30"), utc("2026-03-08T12:00"), -18000), "today")
assert.strictEqual(Sun.dayWord(utc("2026-03-09T04:30"), utc("2026-03-08T12:00"), spring), "tomorrow")
// Back again in the autumn. JPL has this sunrise at 11:26:23 UTC.
const autumn = Sun.offsetSchedule(-14400, utc("2026-11-01T06:00"), -18000)
const halloween = utc("2026-11-01T00:00")
assert.strictEqual(Sun.upcomingSunEvent(Astro.localReport(...NY, halloween, -14400), halloween).clock, "7:26 AM")
assert.strictEqual(Sun.upcomingSunEvent(Astro.localReport(...NY, halloween, autumn), halloween).clock, "6:26 AM")

// Tromso: no wave for the sun, but which of the two it is, and a window for
// the moon that follows a drag.
for (const [when, up] of [["2026-12-21T11:00", false], ["2026-12-21T23:00", false], ["2026-06-21T11:00", true], ["2026-06-21T23:00", true]]) {
  const now = utc(when)
  const r = Astro.localReport(69.65, 18.96, now, 3600)
  assert.strictEqual(Sun.daylightCurve(r, now, 0), null)
  assert.strictEqual(Astro.sunIsUp(69.65, 18.96, now), up, when)
  const w = Sun.chartWindow(r, now, 0)
  assert.ok(w.nowFraction > 0 && w.nowFraction < 1)
  const curve = Moon.moonCurve(69.65, 18.96, Moon.moonEvents(69.65, 18.96, now - 36 * HOUR, now + 36 * HOUR), w.windowStart, w.windowEnd, now, () => "", () => "")
  assert.ok(curve.samples.some((h) => h !== 0))
  const dragged = Sun.chartWindow(r, now, 5 * HOUR)
  assert.strictEqual(dragged.windowStart - w.windowStart, 5 * HOUR)
  assert.strictEqual(dragged.windowEnd - dragged.windowStart, w.windowEnd - w.windowStart)
}
assert.strictEqual(Astro.sunIsUp(40.7, -74, utc("2026-03-07T17:00")), true)
assert.strictEqual(Astro.sunIsUp(40.7, -74, utc("2026-03-07T05:00")), false)
assert.strictEqual(Astro.sunIsUp("", -74, eve), null)
// Everywhere else the window is the sun's own.
for (const shift of [0, 9 * HOUR, 99 * DAY]) {
  const c = Sun.daylightCurve(plain, eve, shift)
  assert.deepStrictEqual(Sun.chartWindow(plain, eve, shift), { windowStart: c.windowStart, windowEnd: c.windowEnd, nowFraction: c.nowFraction })
}
assert.strictEqual(Sun.chartWindow(null, eve, 0), null)

// The last short day before Tromso's polar night still rises and sets, so it
// has a wave: the day after it is the first without one.
let last = null
for (let now = utc("2026-11-20T00:00"); now < utc("2026-12-05T00:00"); now += HOUR) {
  const r = Astro.localReport(69.65, 18.96, now, 3600)
  const nextSet = Sun.upcomingSunEvent(r, now)
  if (nextSet && nextSet.kind === "sunset") last = [now, Sun.daylightCurve(r, now, 0)]
}
assert.ok(last && last[1], "the last day the sun is up has no wave")

console.log("zone tests ok")
