// Where the sun is, and when it rises and sets, computed on this machine: no
// network, no API.
//
// The position is the low-accuracy method of Jean Meeus, "Astronomical
// Algorithms" (2nd ed.), chapter 25, good to a hundredth of a degree, turned
// under the sky by the sidereal time of chapter 12. Rise and set are where the
// height it gives crosses the horizon, found by search, so the sun's own
// movement during the day counts. NOAA's solar calculator uses the same
// chapter and the same horizon.
//
// localReport() answers in the shape of the Open-Meteo daily response Sun.js
// was written against, so the rest of the widget reads it unchanged.

var RADIANS = Math.PI / 180
var DAY_MS = 86400000
var J2000_MS = Date.UTC(2000, 0, 1, 12)
// The sun's center when its top edge shows: 34 minutes of arc of refraction
// and 16 of radius, as almanacs have it, to NOAA's three places.
var HORIZON = -0.833

// Any angle as the same one from -180 up to 180.
function halfTurn(degrees) {
  return degrees - 360 * Math.floor(degrees / 360 + 0.5)
}

// Latitude and longitude where the sun is overhead at `ms`: its declination,
// and its right ascension less the sidereal time at Greenwich.
function subsolarPoint(ms) {
  // Clocks run a minute or so behind the time orbits are reckoned in. The sun
  // moves too little in that to matter here.
  var days = (ms - J2000_MS) / DAY_MS
  var T = days / 36525
  var meanLongitude = 280.46646 + T * (36000.76983 + T * 0.0003032)
  var anomaly = (357.52911 + T * (35999.05029 - T * 0.0001537)) * RADIANS
  var center = (1.914602 - T * (0.004817 + T * 0.000014)) * Math.sin(anomaly)
    + (0.019993 - T * 0.000101) * Math.sin(2 * anomaly)
    + 0.000289 * Math.sin(3 * anomaly)
  // The moon's node sets how far the Earth's axis nods.
  var node = (125.04 - 1934.136 * T) * RADIANS
  var nod = -0.00478 * Math.sin(node)
  var longitude = (meanLongitude + center - 0.00569 + nod) * RADIANS
  var tilt = (23.4392911 - 0.0130042 * T + 0.00256 * Math.cos(node)) * RADIANS

  var ascension = Math.atan2(Math.cos(tilt) * Math.sin(longitude), Math.cos(longitude)) / RADIANS
  var sidereal = 280.46061837 + 360.98564736629 * days + 0.000387933 * T * T + nod * Math.cos(tilt)
  return {
    lat: Math.asin(Math.sin(tilt) * Math.sin(longitude)) / RADIANS,
    lon: halfTurn(ascension - sidereal)
  }
}

// When the sun crosses the meridian of `lon`, the time nearest `nearMs`. The
// first step is out by seconds at most, the second by thousandths.
function noonNear(lon, nearMs) {
  var at = nearMs
  for (var step = 0; step < 2; step++) at += halfTurn(subsolarPoint(at).lon - lon) / 360 * DAY_MS
  return at
}

// Where `height` passes zero between `low`, where it is under, and `high`,
// where it is over, by false position (the Illinois rule).
function risesThrough(height, low, high) {
  var under = height(low)
  var over = height(high)
  var side = 0
  for (var tries = 0; tries < 60; tries++) {
    var at = (low * over - high * under) / (over - under)
    var here = height(at)
    // A billionth is far less than a second, however slow the sun climbs.
    if (Math.abs(here) < 1e-9) return at
    if (here < 0) {
      low = at
      under = here
      if (side < 0) over /= 2
      side = -1
    } else {
      high = at
      over = here
      if (side > 0) under /= 2
      side = 1
    }
  }
  return (low + high) / 2
}

// The solar day around the noon nearest `nearMs`: { noonMs, riseMs, setMs,
// lightMs }, by when the sun passes `level` degrees. null for a crossing that
// isn't there: both when it stays over or under all day, and one of the two on
// the day at each end of a midnight sun. `lightMs` is the time spent over it.
function solarDay(lat, lon, nearMs, level) {
  var noon = noonNear(lon, nearMs)
  var half = DAY_MS / 2
  var sinLat = Math.sin(lat * RADIANS)
  var cosLat = Math.cos(lat * RADIANS)
  var floor = Math.sin(level * RADIANS)

  // Where the sun is at the midnight before, at noon and at the midnight
  // after, and a curve through the three for any time between. `u` is in half
  // days from noon; `late` is how far the sun is from having turned exactly
  // 180 degrees in each.
  var a = subsolarPoint(noon - half)
  var b = subsolarPoint(noon)
  var c = subsolarPoint(noon + half)
  var lateA = halfTurn(lon - a.lon + 180)
  var lateB = halfTurn(lon - b.lon)
  var lateC = halfTurn(lon - c.lon - 180)
  function through(before, middle, after, u) {
    return middle + u * ((after - before) + u * (after + before - 2 * middle)) / 2
  }
  // The sine of the sun's height, less that of `level`.
  function height(u) {
    var north = through(a.lat, b.lat, c.lat, u) * RADIANS
    var turned = (180 * u + through(lateA, lateB, lateC, u)) * RADIANS
    return sinLat * Math.sin(north) + cosLat * Math.cos(north) * Math.cos(turned) - floor
  }

  if (height(0) <= 0) return { noonMs: noon, riseMs: null, setMs: null, lightMs: 0 }
  var rise = height(-1) < 0 ? risesThrough(height, -1, 0) * half : null
  var set = height(1) < 0 ? risesThrough(height, 1, 0) * half : null
  return {
    noonMs: noon,
    riseMs: rise === null ? null : noon + rise,
    setMs: set === null ? null : noon + set,
    lightMs: (set === null ? half : set) - (rise === null ? -half : rise)
  }
}

// solarDay for the local day starting at `midnightMs`, with the standard
// horizon or `horizonDeg`. Either both riseMs and setMs or neither, so one
// can be taken from the other.
function sunTimes(lat, lon, midnightMs, horizonDeg) {
  var level = typeof horizonDeg === "number" ? horizonDeg : HORIZON
  var day = solarDay(lat, lon, midnightMs + DAY_MS / 2, level)
  if (day.riseMs === null || day.setMs === null) day.riseMs = day.setMs = null
  return day
}

// "2026-11-29T06:56" for `ms` in a zone `offsetSeconds` east of UTC,
// rounded to the minute, as Open-Meteo writes it.
function naiveIso(ms, offsetSeconds) {
  if (ms === null || !isFinite(ms)) return null
  return new Date(Math.round((ms + offsetSeconds * 1000) / 60000) * 60000).toISOString().slice(0, 16)
}

// This machine's offset from UTC at `ms`, in seconds east.
function machineOffsetSeconds(ms) {
  return -new Date(ms).getTimezoneOffset() * 60
}

// Seven days back through seven ahead, so a scrub of Sun.SCRUB_REACH chart
// widths still has a crossing on both sides of every point. Open-Meteo shape:
// { utc_offset_seconds, daily: { time, sunrise, sunset } }. Times are clock
// times in the zone `offsetSeconds` east of UTC (this machine's by default).
// Pass a function (Sun.offsetSchedule) to have events beyond a clock change
// labeled in the time that will be showing then.
function localReport(latitude, longitude, nowMs, offsetSeconds) {
  var lat = parseFloat(String(latitude))
  var lon = parseFloat(String(longitude))
  if (!isFinite(lat) || !isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) return null
  var now = typeof nowMs === "number" && isFinite(nowMs) ? nowMs : Date.now()
  var given = typeof offsetSeconds === "function" ? offsetSeconds(now) : offsetSeconds
  var offset = typeof given === "number" && isFinite(given) ? given : machineOffsetSeconds(now)

  var todayMidnight = Math.floor((now + offset * 1000) / DAY_MS) * DAY_MS - offset * 1000
  var daily = { time: [], sunrise: [], sunset: [] }
  for (var day = -7; day <= 7; day++) {
    var midnight = todayMidnight + day * DAY_MS
    var times = solarDay(lat, lon, midnight + DAY_MS / 2, HORIZON)
    daily.time.push(naiveIso(midnight, offset).slice(0, 10))
    daily.sunrise.push(naiveIso(times.riseMs, offset))
    daily.sunset.push(naiveIso(times.setMs, offset))
  }
  var report = { utc_offset_seconds: offset, daily: daily }
  // The times stay in the one offset, so they read back as the same instants;
  // Sun.js labels each with its own.
  if (typeof offsetSeconds === "function") report.offset_at = offsetSeconds
  return report
}

// Whether the sun is up at `nowMs`. When Sun.daylightCurve has no wave to
// draw, true is midnight sun and false is polar night. null without a place.
function sunIsUp(latitude, longitude, nowMs) {
  var lat = parseFloat(String(latitude))
  var lon = parseFloat(String(longitude))
  if (!isFinite(lat) || !isFinite(lon)) return null
  // The day around the nearest noon, by the same reckoning as the wave's.
  var day = solarDay(lat, lon, nowMs, HORIZON)
  return day.lightMs > 0 && (day.riseMs === null || nowMs >= day.riseMs) && (day.setMs === null || nowMs < day.setMs)
}

// The next solar noon after `nowMs` and that day's daylight, to the second:
// { noonMs, tomorrow, daylightMs, changeMs } (changeMs against the day
// before, null when that day has no sunrise or sunset). null when the coming
// days have no sunrise and sunset.
function nextNoon(latitude, longitude, nowMs, offsetSeconds) {
  var lat = parseFloat(String(latitude))
  var lon = parseFloat(String(longitude))
  if (!isFinite(lat) || !isFinite(lon)) return null
  var given = typeof offsetSeconds === "function" ? offsetSeconds(nowMs) : offsetSeconds
  var offset = typeof given === "number" && isFinite(given) ? given : machineOffsetSeconds(nowMs)
  var todayMidnight = Math.floor((nowMs + offset * 1000) / DAY_MS) * DAY_MS - offset * 1000
  for (var day = 0; day <= 1; day++) {
    var midnight = todayMidnight + day * DAY_MS
    var t = sunTimes(lat, lon, midnight)
    if (t.riseMs === null) {
      // Not past a noon still to come, or tomorrow's would be called next.
      if (t.noonMs > nowMs) return null
      continue
    }
    if (t.noonMs < nowMs) continue
    var before = sunTimes(lat, lon, midnight - DAY_MS)
    var length = t.lightMs
    return {
      noonMs: t.noonMs,
      tomorrow: day === 1,
      daylightMs: length,
      changeMs: before.riseMs === null ? null : length - before.lightMs
    }
  }
  return null
}

if (typeof module !== "undefined") {
  module.exports = {
    subsolarPoint: subsolarPoint,
    sunTimes: sunTimes,
    naiveIso: naiveIso,
    localReport: localReport,
    sunIsUp: sunIsUp,
    nextNoon: nextNoon
  }
}
