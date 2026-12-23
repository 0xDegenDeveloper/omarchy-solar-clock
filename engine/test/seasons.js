#!/usr/bin/env node
"use strict"

// A year of daylight, and how much of the year is gone.
const assert = require("assert")
const Seasons = require("../Seasons.js")

const DAY = 86400000
const months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
const dates = offset => ms => { const d = new Date(ms + offset * 1000); return months[d.getUTCMonth()] + " " + d.getUTCDate() }
function year(lat, lon, when, hours) {
  const now = Date.parse(when), offset = hours * 3600
  const light = Seasons.daylightYear(lat, lon, now, offset)
  return { light, curve: Seasons.yearCurve(light, now, offset, dates(offset)), line: Seasons.daylightLine(light), change: Seasons.daylightChange(light) }
}
const labels = y => y.curve.markers.map(m => m.place + " " + m.text)

// Woodstock, New York. Published tables: 15h 15m on June 21, 9h 7m on December 21.
const north = year(42.0409, -74.1182, "2026-12-23T12:00:00-05:00", -5)
assert.deepStrictEqual(labels(north), ["peak Jun 21, 15h 15m", "trough Dec 21, 9h 7m"])
assert.strictEqual(north.line, "9h 7m today")
assert.match(north.change, /^\d+s longer than yesterday$/)
assert.strictEqual(north.light.days, 365)
assert.strictEqual(north.curve.samples.length, 121)
assert.ok(Math.abs(north.curve.nowFraction - (356 + 0.5) / 365) < 1e-9)
// Above the line for days over 12 hours. The wave is at its label.
assert.ok(north.curve.samples[57] > 0.26 && north.curve.samples[0] < -0.2)

// The other way up in the south, where the shortest comes first.
const south = year(-33.87, 151.21, "2026-03-01T12:00:00+11:00", 11)
assert.deepStrictEqual(labels(south).map(l => l.replace(/,.*/, "")), ["trough Jun 21", "peak Dec 22"].map(l => l))
assert.match(south.change, /^2m \d+s shorter than yesterday$/)
assert.ok(south.curve.samples[0] > 0 && south.curve.samples[60] < 0)

// Tromso: the sun stays up, then stays down. The dates are the middle of each.
const polar = year(69.65, 18.96, "2026-06-10T12:00:00+02:00", 2)
assert.deepStrictEqual(labels(polar).map(l => l.replace(/[A-Z][a-z]+ \d+/, "date")), ["peak date, 24h", "trough date, 0h"])
assert.match(labels(polar)[0], /Jun 2[01]/)
assert.match(labels(polar)[1], /Dec 2[123]/)
assert.strictEqual(polar.line, "24h today")
assert.strictEqual(polar.change, "Same as yesterday, give or take")
assert.strictEqual(year(69.65, 18.96, "2026-12-10T12:00:00+01:00", 1).line, "0h today")
// In the far south the sun stays up across New Year.
assert.match(labels(year(-77.85, 166.67, "2026-07-01T12:00:00+12:00", 12)).find(l => l.startsWith("peak")), /Dec 2[123], 24h/)
for (const lat of [90, -90]) for (const s of year(lat, 0, "2026-05-05T12:00:00Z", 0).curve.samples) assert.ok(s >= -1 && s <= 1)

// On the equator there is no longest day to speak of, so it is said once.
const flat = year(0, -78.5, "2026-05-05T12:00:00-05:00", -5)
// 12h 7m 31s in December: the sun is slower round then, by half a minute a day.
assert.deepStrictEqual(labels(flat), ["peak About 12h 8m all year"])
assert.strictEqual(flat.change, "Same as yesterday, give or take")
assert.strictEqual(labels(year(5, 0, "2026-05-05T12:00:00Z", 0)).length, 2)

// The place's own calendar: still 2027 in New York, already 2028 in Tokyo.
const eve = "2027-12-31T20:00:00Z"
assert.strictEqual(year(40.7, -74, eve, -5).light.days, 365)
assert.strictEqual(year(40.7, -74, eve, -5).light.today, 364)
const leap = year(35.69, 139.69, eve, 9)
assert.strictEqual(leap.light.days, 366)
assert.strictEqual(leap.light.today, 0)
assert.match(leap.change, /longer than yesterday$/)
assert.ok(leap.curve.nowFraction >= 0 && leap.curve.nowFraction < 1 / 366)

// A place with no sense to it.
assert.strictEqual(Seasons.daylightYear("x", 0, 0, 0), null)
assert.strictEqual(Seasons.yearCurve(null, 0, 0, String), null)
assert.strictEqual(Seasons.daylightLine(null), "")

// Year so far.
const sofar = (when, hours) => Seasons.yearSoFar(Date.parse(when), hours * 3600)
assert.deepStrictEqual(sofar("2026-01-01T00:00:00-05:00", -5), { year: 2026, fraction: 0, done: "0% done", left: "365 days left" })
assert.deepStrictEqual([sofar("2026-12-23T07:00:00-05:00", -5)].map(y => [y.done, y.left])[0], ["97% done", "9 days left"])
const last = sofar("2026-12-31T23:59:59-05:00", -5)
assert.deepStrictEqual([last.done, last.left, last.year], ["99% done", "1 day left", 2026])
assert.strictEqual(sofar(eve, 9).year, 2028)
assert.strictEqual(sofar(eve, 9).left, "366 days left")
assert.ok(Math.abs(sofar("2028-07-02T00:00:00Z", 0).fraction - 0.5) < 1e-9)

console.log("seasons.js: ok")
