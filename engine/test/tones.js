// What color the sky or the season is at a moment, and which season it is.
const assert = require("node:assert")
const Tones = require("../Tones.js")
const at = Date.parse

// The equinoxes and solstices, against the published times, to the hour.
for (const [year, times] of [
  [2026, ["2026-03-20T14:46Z", "2026-06-21T08:25Z", "2026-09-23T00:05Z", "2026-12-21T20:50Z"]],
  [2027, ["2027-03-20T20:25Z", "2027-06-21T14:11Z", "2027-09-23T06:02Z", "2027-12-22T02:42Z"]]
]) Tones.seasonTurns(year).forEach((ms, i) => assert.ok(Math.abs(ms - at(times[i])) < 90 * 60000, `${times[i]}: ${new Date(ms).toISOString()}`))

const NY = -5 * 3600
assert.deepStrictEqual(Tones.seasonNow(42, at("2026-12-23T12:00:00-05:00"), NY), { name: "Winter", day: 3, days: 89, left: 87, next: "spring", line: "87 days until spring" })
assert.strictEqual(Tones.seasonNow(-34, at("2026-12-23T12:00:00+11:00"), 11 * 3600).name, "Summer")
assert.strictEqual(Tones.seasonNow(42, at("2027-01-05T12:00:00-05:00"), NY).day, 16)
assert.strictEqual(Tones.seasonNow(42, at("2027-03-19T12:00:00-04:00"), -4 * 3600).line, "Spring starts tomorrow")
// From the first minute of the day it turns.
assert.deepStrictEqual([at("2027-03-20T00:01:00-04:00"), at("2027-03-19T23:59:00-04:00")].map(ms => Tones.seasonNow(42, ms, -4 * 3600).name), ["Spring", "Winter"])
assert.strictEqual(Tones.seasonNow(42, at("2027-10-01T12:00:00-04:00"), -4 * 3600).name, "Fall")
for (let d = 0; d < 800; d++) {
  const s = Tones.seasonNow(42, at("2026-01-01T12:00:00Z") + d * 86400000, 0)
  assert.ok(s.day >= 1 && s.day <= s.days && s.left >= 1 && s.day + s.left === s.days + 1, JSON.stringify(s))
}

// The sky in Woodstock on December 23: rise 7:22 AM, noon 11:56, set 4:29 PM.
const tone = (time) => Tones.skyTone(42.04, -74.12, at(`2026-12-23T${time}:00-05:00`))
assert.deepStrictEqual([tone("07:22").from, tone("07:22").t], ["rise", 0])
assert.deepStrictEqual([tone("16:29").from, tone("16:29").t], ["set", 0])
assert.deepStrictEqual(tone("01:00"), { from: "rise", to: "night", t: 1 })
assert.strictEqual(tone("11:50").to, "day")
assert.ok(tone("11:50").t > 0.95)
// No jumps: each side of a change of palette has faded all the way there.
for (const lat of [0, 42, -34, 56, 64, 66, 69.65, -78]) for (const day of ["2026-12-23", "2027-03-20", "2027-06-21"]) {
  const list = Tones.skyTones(lat, 10, at(day + "T00:00Z"), at(day + "T00:00Z") + 86400000, 288)
  assert.strictEqual(list.length, 289)
  list.forEach((b, i) => {
    assert.ok(b.t >= 0 && b.t <= 1)
    const a = list[i - 1]
    if (a && a.from !== b.from) assert.ok(a.t > 0.95 && b.t > 0.95, `${lat} ${day} ${i}: ${a.from} ${a.t} to ${b.from} ${b.t}`)
  })
}

// A few days into a season the year has its color, and just before it's nearly there.
const start = Date.UTC(2026, 0, 1)
const inYear = (ms, lat) => Tones.yearTones(lat, 365)[Math.round((ms - start) / 86400000)]
for (const [lat, names] of [[42, ["spring", "summer", "fall", "winter"]], [-34, ["fall", "winter", "spring", "summer"]]]) Tones.seasonTurns(2026).forEach((turn, i) => {
  assert.deepStrictEqual(inYear(turn + 3 * 86400000, lat).from + inYear(turn + 3 * 86400000, lat).t, names[i] + 0, `${lat} ${i}`)
  const before = inYear(turn - 4 * 86400000, lat)
  assert.ok(before.to === names[i] && before.t > 0.7, `${lat} ${i} ${JSON.stringify(before)}`)
})
console.log("tones.js: ok")
