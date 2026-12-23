#!/usr/bin/env node
"use strict"

// The sun and the moon against official values, and which events get shown.
//
// Rise and set times are from MET Norway's Sunrise API 3.0 (api.met.no,
// CC BY 4.0), fetched 2026-12-23, in UTC and rounded down to the minute as
// they give them. How much of the moon is lit, and the new and full moons, are
// from JPL Horizons' positions (ssd.jpl.nasa.gov), fetched the same day.

const assert = require("assert")
const Astro = require("../Astro.js")
const Sun = require("../Sun.js")
const Moon = require("../Moon.js")
const MINUTE = 60000, HOUR = 60 * MINUTE, DAY = 24 * HOUR
const utc = (s) => Date.parse(s + "Z")

// Place, latitude, longitude, body, rise, set.
const official = [
  ["Greenwich", 51.48, 0, "sun", "2026-12-23T08:04", "2026-12-23T15:54"],
  ["Greenwich", 51.48, 0, "sun", "2027-04-10T05:16", "2027-04-10T18:47"],
  ["Quito", -0.18, -78.47, "sun", "2026-12-23T11:08", "2026-12-23T23:17"],
  ["Quito", -0.18, -78.47, "sun", "2027-04-10T11:12", "2027-04-10T23:18"],
  ["Oslo", 59.91, 10.75, "sun", "2026-12-23T08:18", "2026-12-23T14:13"],
  ["Oslo", 59.91, 10.75, "sun", "2027-04-10T04:16", "2027-04-10T18:21"],
  ["Tromso", 69.65, 18.96, "sun", "2027-04-10T03:08", "2027-04-10T18:25"],
  ["Sydney", -33.87, 151.21, "sun", "2026-12-22T18:41", "2026-12-23T09:06"],
  ["Sydney", -33.87, 151.21, "sun", "2027-04-09T20:13", "2027-04-10T07:39"],
  ["Ushuaia", -54.8, -68.3, "sun", "2026-12-23T07:52", "2026-12-24T01:12"],
  ["Ushuaia", -54.8, -68.3, "sun", "2027-04-10T11:14", "2027-04-10T21:53"],
  // Where each day's sun is far from the last one's, near the polar circles,
  // and either side of a midnight sun.
  ["Reykjavik's latitude", 64.15, 0, "sun", "2026-05-24T02:17", "2026-05-24T21:38"],
  ["Rovaniemi's latitude", 66.5, 0, "sun", "2026-07-07T00:23", "2026-07-07T23:35"],
  ["Tromso's latitude", 69.65, 0, "sun", "2026-05-17T00:32", "2026-05-17T23:47"],
  ["Tromso's latitude", 69.65, 0, "sun", "2026-07-26T00:23", "2026-07-26T23:28"],
  ["Tromso's latitude", 69.65, 0, "sun", "2026-11-27T11:40", "2026-11-27T11:54"],
  ["Longyearbyen's latitude", 78.2, 0, "sun", "2026-04-17T01:10", "2026-04-17T23:14"],
  ["McMurdo's latitude", -77.85, 0, "sun", "2026-02-21T01:33", "2026-02-21T22:37"],
  ["85 north", 85, 0, "sun", "2026-03-30T01:43", "2026-03-30T23:16"],
  ["Greenwich", 51.48, 0, "moon", "2026-12-23T14:48", "2026-12-23T07:54"],
  ["Greenwich", 51.48, 0, "moon", "2027-04-10T06:16", null],
  ["Quito", -0.18, -78.47, "moon", "2026-12-23T23:08", "2026-12-23T10:31"],
  ["Quito", -0.18, -78.47, "moon", "2027-04-10T14:14", "2027-04-11T02:43"],
  ["Oslo", 59.91, 10.75, "moon", "2026-12-23T12:26", "2026-12-23T08:45"],
  ["Oslo", 59.91, 10.75, "moon", "2027-04-10T04:19", null],
  ["Sydney", -33.87, 151.21, "moon", "2026-12-23T08:32", "2026-12-22T17:06"],
  ["Sydney", -33.87, 151.21, "moon", "2027-04-09T23:32", "2027-04-10T09:27"],
  ["Ushuaia", -54.8, -68.3, "moon", "2026-12-24T01:43", "2026-12-23T06:28"],
  ["Ushuaia", -54.8, -68.3, "moon", "2027-04-10T16:38", "2027-04-10T22:49"],
]
for (const [place, lat, lon, body, rise, set] of official) {
  for (const [kind, time] of [["rise", rise], ["set", set]]) {
    if (!time) continue
    // The middle of the minute they rounded down to.
    const want = utc(time) + MINUTE / 2
    let mine
    if (body === "moon") mine = Moon.moonEvents(lat, lon, want - 3 * HOUR, want + 3 * HOUR).filter((e) => e.kind === "moon" + kind).map((e) => e.at)
    else mine = [-1, 0, 1].map((d) => Astro.sunTimes(lat, lon, Math.floor(want / DAY + d) * DAY)[kind + "Ms"])
    const off = Math.min(...mine.map((at) => Math.abs(at - want)))
    // Half a minute of that is their rounding.
    assert.ok(off < (body === "sun" ? 1.5 : Math.abs(lat) > 60 ? 3 : 2) * MINUTE, `${place} ${body}${kind} ${time}: ${(off / MINUTE).toFixed(1)} minutes off`)
  }
}
// Midwinter in Tromso has neither.
assert.strictEqual(Astro.sunTimes(69.65, 18.96, utc("2026-12-22T23:00")).riseMs, null)

// The first day of a midnight sun rises and doesn't set, and the last sets
// without having risen. Both are in the report, and the light is most of 24 hours.
const Seasons = require("../Seasons.js")
for (const [day, kind, clock, left] of [["2026-05-18", "sunrise", "00:04", 23.9], ["2026-07-25", "sunset", "23:50", 23.8]]) {
  const noon = utc(day + "T12:00")
  const r = Astro.localReport(69.65, 0, noon, 0)
  const i = r.daily.time.indexOf(day)
  assert.ok(Math.abs(utc(r.daily[kind][i]) - utc(day + "T" + clock)) <= 3 * MINUTE, r.daily[kind][i])
  assert.strictEqual(r.daily[kind === "sunrise" ? "sunset" : "sunrise"][i], null)
  const both = Astro.sunTimes(69.65, 0, utc(day + "T00:00"))
  assert.deepStrictEqual([both.riseMs, both.setMs], [null, null])
  const year = Seasons.daylightYear(69.65, 0, noon, 0)
  assert.ok(Math.abs(year.light[year.today] / HOUR - left) < 0.1, day + ": " + year.light[year.today] / HOUR)
  // Up all day but for those few minutes.
  const at = utc(r.daily[kind][i]), before = kind === "sunrise"
  assert.deepStrictEqual([-2, 2].map((m) => Astro.sunIsUp(69.65, 0, at + m * MINUTE)), [!before, before])
}
// The sun overhead at the 2026 solstices and equinoxes, from JPL Horizons.
for (const [when, lat] of [["2026-06-21T08:24", 23.438], ["2026-12-21T20:50", -23.437], ["2026-03-20T14:46", 0], ["2026-09-23T00:05", 0]])
  assert.ok(Math.abs(Astro.subsolarPoint(utc(when)).lat - lat) < 0.005, when + " " + Astro.subsolarPoint(utc(when)).lat)

for (const [when, lit] of [["2024-02-29T00:00", 0.8318], ["2027-06-10T12:00", 0.3942], ["2031-11-05T06:00", 0.6896], ["2035-08-20T18:00", 0.9703]])
  assert.ok(Math.abs(Moon.phase(utc(when)).illumination - lit) < 0.004, "lit " + when)
const phases = Moon.principalPhases(utc("2030-01-01T00:00"), utc("2030-02-05T00:00"))
assert.deepStrictEqual(phases.map((p) => p.kind), ["new", "full", "new"])
;["2030-01-04T02:49:34", "2030-01-19T15:54:23", "2030-02-02T16:07:32"].forEach((at, i) =>
  assert.ok(Math.abs(phases[i].at - utc(at)) < 15 * MINUTE, phases[i].kind + " moon " + at))

// Near the Arctic Circle in summer the sun sets after midnight, so a calendar
// day can have no sunset, or one that comes before its sunrise. The wave is
// there all the same, and agrees with the bar about what is next.
const iso = (ms) => new Date(ms).toISOString().slice(0, 16)
for (const [place, lat, lon, offset, from, to] of [
  ["Reykjavik", 64.15, -21.94, 0, "2026-06-10T00:00", "2026-06-30T00:00"],
  ["Nome", 64.5, -165.41, -8 * 3600, "2026-05-20T00:00", "2026-07-25T00:00"],
  ["Oulu", 65.01, 25.47, 3 * 3600, "2026-06-01T00:00", "2026-06-15T00:00"]
]) for (let now = utc(from); now < utc(to); now += 97 * MINUTE) {
  const where = `${place} ${iso(now)}`
  const report = Astro.localReport(lat, lon, now, offset)
  const curve = Sun.daylightCurve(report, now, 0)
  assert.ok(curve, where + ": no wave")
  const next = curve.markers.find((m) => m.role === "next")
  const bar = Sun.upcomingSunEvent(report, now)
  assert.ok(next && next.kind === bar.kind && next.clock === bar.clock, `${where}: next is ${next && next.kind + " " + next.clock}, the bar says ${bar.kind} ${bar.clock}`)
  assert.ok(curve.nowFraction > 0 && curve.nowFraction < 1, where)
}
// Reykjavik, 15 June 2026: set at 23:58 the evening before, up at 2:57 AM,
// and set again at midnight.
const june = Sun.daylightCurve(Astro.localReport(64.15, -21.94, utc("2026-06-15T12:00"), 0), utc("2026-06-15T12:00"), 0)
assert.deepStrictEqual(june.markers.map((m) => [m.kind, m.role]), [["sunset", "context"], ["sunrise", "prev"], ["sunset", "next"], ["sunrise", "context"]])

// The first day of the year the sun comes up again: the day before has a noon,
// but no daylight to speak of. It isn't tomorrow's noon that is next.
const murmansk = [68.97, 33.09, utc("2026-01-10T04:38"), 3 * 3600]
const noon = Astro.nextNoon(...murmansk)
assert.ok(noon === null || noon.noonMs < utc("2026-01-10T12:00"), "skipped a noon: " + (noon && iso(noon.noonMs)))

console.log("accuracy tests ok")
