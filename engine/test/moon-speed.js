#!/usr/bin/env node
"use strict"

// The moon's rises, sets, noons and wave are read off a track interpolated
// between a few exact positions. These check it against exact positions
// throughout, and that few of those are worked out.
const assert = require("assert")
const Moon = require("../Moon.js")

const DAY = 86400000
const start = Date.parse("2026-12-23T07:00:00Z")
const exact = (t, lat, lon) => { const a = Moon.moonAltitude(t, lat, lon); return a.alt - a.horizon }

// The plain way: exact positions every 10 minutes, each crossing halved down.
function crossings(f, from, to, rising) {
  const out = []
  for (let t = from; t + 600000 <= to; t += 600000) {
    const a = f(t), b = f(t + 600000)
    if ((a < 0) === (b < 0) || (rising && !(a < 0 && b - a < 90))) continue
    let lo = t, hi = t + 600000
    for (let k = 0; k < 20; k++) { const mid = (lo + hi) / 2; if ((f(mid) < 0) === (a < 0)) lo = mid; else hi = mid }
    out.push({ at: (lo + hi) / 2, up: b >= 0 })
  }
  return out
}

for (const [lat, lon] of [[36.853, -75.978], [-33.87, 151.21], [0, 179.9], [64.15, -21.94], [69.65, 18.96]]) {
  const from = start, to = start + 30 * DAY
  const want = crossings(t => exact(t, lat, lon), from, to)
  const got = Moon.moonEvents(lat, lon, from, to)
  assert.deepStrictEqual(got.map(e => e.kind), want.map(e => e.up ? "moonrise" : "moonset"), "events at " + lat)
  got.forEach((e, i) => assert.ok(Math.abs(e.at - want[i].at) < 10000, lat + " event off by " + (e.at - want[i].at)))

  for (let d = 0; d < 30; d += 2.3) {
    const t = start + d * DAY
    const noon = crossings(x => Moon.moonAltitude(x, lat, lon).hourAngle, t, t + 2 * DAY, true)[0].at
    assert.ok(Math.abs(Moon.nextTransit(t, lat, lon) - noon) < 10000, "lunar noon at " + lat)
  }

  const curve = Moon.moonCurve(lat, lon, got, start, start + DAY, start, () => "", () => "")
  const heights = curve.samples.map((_, i) => exact(start + i / 120 * DAY, lat, lon))
  const swing = Math.max(...heights.map(Math.abs))
  curve.samples.forEach((s, i) => assert.ok(Math.abs(s - heights[i] / swing) < 0.001, "wave at " + lat))
}

// New and full moons, against stepping through the days.
const past = (t, target) => (((Moon.phase(t).age - target) % 1) + 1.5) % 1 - 0.5
for (const [kind, target] of [["new", 0], ["full", 0.5]]) {
  const want = []
  for (let t = start; t < start + 400 * DAY; t += DAY / 4) {
    let lo = t, hi = t + DAY / 4
    if (!(past(lo, target) < 0 && past(hi, target) >= 0 && past(hi, target) < 0.25)) continue
    for (let k = 0; k < 25; k++) { const mid = (lo + hi) / 2; if (past(mid, target) < 0) lo = mid; else hi = mid }
    want.push(hi)
  }
  const got = Moon.principalPhases(start, start + 400 * DAY).filter(p => p.kind === kind)
  assert.strictEqual(got.length, want.length, kind + " moons")
  got.forEach((p, i) => assert.ok(Math.abs(p.at - want[i]) < 60000, kind + " moon off by " + (p.at - want[i])))
  // From just either side of one, it is this one or the one after.
  assert.ok(Math.abs(Moon.nextPhase(want[3] - 600000, target) - want[3]) < 60000)
  assert.ok(Math.abs(Moon.nextPhase(want[3] + 600000, target) - want[4]) < 60000)
}
const month = Moon.cycleCurve(start, 0, [], () => "")
month.samples.forEach((s, i) => assert.ok(
  Math.abs(s + Math.cos(2 * Math.PI * Moon.phase(month.windowStart + i / 120 * Moon.SYNODIC_MS).age)) < 0.001, "month's wave"))

// Every exact position solves the moon's orbit, the slow part; it is the only
// thing here that calls atan2.
const atan2 = Math.atan2
let calls = 0
Math.atan2 = (y, x) => { calls++; return atan2(y, x) }
Moon.moonAltitude(start, 36.853, -75.978)
const each = calls
calls = 0
const events = Moon.moonEvents(36.853, -75.978, start - 30 * 3600000, start + 30 * 3600000)
Moon.moonCurve(36.853, -75.978, events, start - DAY / 2, start + DAY / 2, start, () => "", () => "")
Moon.nextTransit(start, 36.853, -75.978)
assert.ok(calls / each <= 60, "exact positions worked out: " + calls / each)
calls = 0
Moon.cycleCurve(start, 0, Moon.principalPhases(start - 40 * DAY, start + 40 * DAY), () => "")
Math.atan2 = atan2
assert.ok(calls / each <= 80, "exact positions for the month: " + calls / each)

console.log("moon speed tests ok")
