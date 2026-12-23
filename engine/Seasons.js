// The year: how long each of its days is, and how much of it has gone.
// Computed on this machine, from Astro.js's sunrises and sunsets.

// In the apps every engine file shares one scope, so these are already there,
// and a second var leaves them as they are. Node keeps files apart.
if (typeof module !== "undefined") {
  var sunTimes = require("./Astro.js").sunTimes
  var subsolarPoint = require("./Astro.js").subsolarPoint
  var formatSpan = require("./Sun.js").formatSpan
  var formatDuration = require("./Sun.js").formatDuration
}

var YEAR_DAY_MS = 86400000
var YEAR_SAMPLES = 120

// Milliseconds of daylight in the local day starting at `midnightMs`: all of
// it or none on a day the sun never crosses the horizon.
function daylightMs(lat, lon, midnightMs) {
  var t = sunTimes(lat, lon, midnightMs)
  if (t.riseMs !== null) return t.setMs - t.riseMs
  // The noon sun is 90 degrees up, less how far north or south it is.
  return Math.abs(lat - subsolarPoint(t.noonMs).lat) < 90 ? YEAR_DAY_MS : 0
}

// The calendar year `nowMs` is in, `offsetSeconds` east of UTC.
function calendarYear(nowMs, offsetSeconds) {
  var shift = (Number(offsetSeconds) || 0) * 1000
  var year = new Date(nowMs + shift).getUTCFullYear()
  var start = Date.UTC(year, 0, 1) - shift
  var end = Date.UTC(year + 1, 0, 1) - shift
  return { year: year, start: start, end: end, days: Math.round((end - start) / YEAR_DAY_MS) }
}

// Every day's length in the year `nowMs` is in, for the functions below:
// { start, days, today, light: [ms], before }, `before` being the day before
// the first. Good all day, and slow enough to be worth keeping.
function daylightYear(latitude, longitude, nowMs, offsetSeconds) {
  var lat = parseFloat(String(latitude))
  var lon = parseFloat(String(longitude))
  if (!isFinite(lat) || !isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) return null
  var y = calendarYear(nowMs, offsetSeconds)
  var light = []
  for (var i = 0; i < y.days; i++) light.push(daylightMs(lat, lon, y.start + i * YEAR_DAY_MS))
  return {
    start: y.start,
    days: y.days,
    today: Math.floor((nowMs - y.start) / YEAR_DAY_MS),
    light: light,
    before: daylightMs(lat, lon, y.start - YEAR_DAY_MS)
  }
}

// The day with the most light (sign 1) or the least (-1). Where the sun stays
// up or down for weeks, the middle of them, which can run across New Year.
function extremeDay(light, sign) {
  var n = light.length
  var best = 0
  for (var i = 1; i < n; i++) if (sign * light[i] > sign * light[best]) best = i
  var from = best
  var to = best
  while (to - from < n - 1 && light[(from - 1 + n) % n] === light[best]) from--
  while (to - from < n - 1 && light[(to + 1) % n] === light[best]) to++
  return (Math.floor((from + to) / 2) + 2 * n) % n
}

function daylightSpan(ms) {
  return ms <= 0 ? "0h" : formatSpan(ms)
}

// The year as a wave, in the shape of Moon.js's cycleCurve: above the line
// for days longer than 12 hours, 1 at 24 and -1 at none. `date` writes an
// instant as a date. Near the equator every day is the same, and it says so.
function yearCurve(year, nowMs, offsetSeconds, date) {
  if (!year) return null
  var n = year.days
  var light = year.light
  var samples = []
  for (var s = 0; s <= YEAR_SAMPLES; s++) {
    // Each day's length belongs to its noon.
    var at = Math.max(0, Math.min(n - 1, s / YEAR_SAMPLES * n - 0.5))
    var i = Math.min(n - 2, Math.floor(at))
    var ms = light[i] + (light[i + 1] - light[i]) * (at - i)
    samples.push(ms / (YEAR_DAY_MS / 2) - 1)
  }
  function marker(day, kind, place) {
    return {
      kind: kind,
      text: date(year.start + (day + 0.5) * YEAR_DAY_MS) + ", " + daylightSpan(light[day]),
      place: place,
      role: "turn",
      fraction: (day + 0.5) / n
    }
  }
  var longest = extremeDay(light, 1)
  var shortest = extremeDay(light, -1)
  var markers = [marker(longest, "longest", "peak"), marker(shortest, "shortest", "trough")]
  if (light[longest] - light[shortest] < 120000) {
    markers = [marker(Math.floor(n / 2), "every", "peak")]
    markers[0].text = "About " + daylightSpan(light[longest]) + " all year"
  }
  markers.sort(function(a, b) { return a.fraction - b.fraction })
  return {
    windowStart: year.start,
    windowEnd: year.start + n * YEAR_DAY_MS,
    nowFraction: (nowMs - year.start) / (n * YEAR_DAY_MS),
    events: [],
    markers: markers,
    samples: samples
  }
}

// "9h 7m today"
function daylightLine(year) {
  return year ? daylightSpan(year.light[year.today]) + " today" : ""
}

// "1m 7s shorter than yesterday"
function daylightChange(year) {
  if (!year) return ""
  var change = year.light[year.today] - (year.today > 0 ? year.light[year.today - 1] : year.before)
  if (Math.abs(change) < 1500) return "Same as yesterday, give or take"
  return formatDuration(change) + (change > 0 ? " longer" : " shorter") + " than yesterday"
}

// How much of the year has gone: { year, fraction, done, left }, as in
// "97% done" and "9 days left", today being one of them.
function yearSoFar(nowMs, offsetSeconds) {
  var y = calendarYear(nowMs, offsetSeconds)
  var fraction = (nowMs - y.start) / (y.end - y.start)
  var left = Math.ceil((y.end - nowMs) / YEAR_DAY_MS)
  return {
    year: y.year,
    fraction: fraction,
    done: Math.floor(fraction * 100) + "% done",
    left: left + (left === 1 ? " day" : " days") + " left"
  }
}

if (typeof module !== "undefined") {
  module.exports = {
    daylightYear: daylightYear,
    yearCurve: yearCurve,
    daylightLine: daylightLine,
    daylightChange: daylightChange,
    yearSoFar: yearSoFar
  }
}
