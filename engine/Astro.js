// Sunrise and sunset computed on this machine: no network, no API.
//
// The solar position and sunrise maths are omarchy.elsewhen's (GlobeModel.js
// subsolarPoint, Sun.js sunTimes; MIT, see LICENSE.omarchy): a low-precision solar
// ephemeris good to about a minute, with the standard -0.833 degree horizon
// for refraction and the sun's radius, the figure published tables use.
//
// localReport() answers in the shape of the Open-Meteo daily response Sun.js
// was written against, so the rest of the widget reads it unchanged.

var DEG = Math.PI / 180
var AXIAL_TILT = 23.44
var HORIZON = -0.833
var DAY_MS = 86400000

// Latitude and longitude where the sun is overhead at `ms`.
function subsolarPoint(ms) {
  var d = new Date(ms)
  var jd = ms / DAY_MS + 2440587.5
  var n = jd - 2451545.0
  var L = (280.460 + 0.9856474 * n) % 360            // mean longitude
  var g = ((357.528 + 0.9856003 * n) % 360) * DEG    // mean anomaly
  var lambda = (L + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g)) * DEG  // ecliptic longitude
  var eps = (AXIAL_TILT - 0.0000004 * n) * DEG       // obliquity, slowly drifting

  var decl = Math.asin(Math.sin(eps) * Math.sin(lambda)) / DEG

  // Equation of time, then the subsolar meridian.
  var alpha = Math.atan2(Math.cos(eps) * Math.sin(lambda), Math.cos(lambda)) / DEG
  var eot = (L - alpha + 540) % 360 - 180
  var utcHours = d.getUTCHours() + d.getUTCMinutes() / 60 + d.getUTCSeconds() / 3600
  var lon = -15 * (utcHours - 12) - eot
  lon = ((lon + 540) % 360) - 180

  return { lat: decl, lon: lon }
}

function wrap180(deg) {
  return ((deg + 540) % 360) - 180
}

// Local solar noon nearest `nearMs`. The subsolar meridian moves 15 degrees
// an hour, so three corrections take the residual below a second.
function solarNoonMs(lon, nearMs) {
  var t = nearMs
  for (var i = 0; i < 3; i++) {
    var sub = subsolarPoint(t)
    t += wrap180(sub.lon - lon) / 15 * 3600000
  }
  return t
}

// Sunrise and sunset instants for the local day starting at `midnightMs`,
// or with `horizonDeg` the instants the sun crosses that height.
// null for either on a day the sun never crosses it.
function sunTimes(lat, lon, midnightMs, horizonDeg) {
  var noon = solarNoonMs(lon, midnightMs + DAY_MS / 2)
  var dec = subsolarPoint(noon).lat
  var h = typeof horizonDeg === "number" ? horizonDeg : HORIZON
  var cosH = (Math.sin(h * DEG) - Math.sin(lat * DEG) * Math.sin(dec * DEG))
           / (Math.cos(lat * DEG) * Math.cos(dec * DEG))
  if (cosH <= -1 || cosH >= 1) return { riseMs: null, setMs: null, noonMs: noon }
  var halfDayMs = Math.acos(cosH) / DEG / 15 * 3600000
  return { riseMs: noon - halfDayMs, setMs: noon + halfDayMs, noonMs: noon }
}

function pad2(n) {
  return (n < 10 ? "0" : "") + n
}

// "2026-11-29T06:56" for `ms` in a zone `offsetSeconds` east of UTC,
// rounded to the minute, as Open-Meteo writes it.
function naiveIso(ms, offsetSeconds) {
  if (ms === null || !isFinite(ms)) return null
  var d = new Date(Math.round((ms + offsetSeconds * 1000) / 60000) * 60000)
  return d.getUTCFullYear() + "-" + pad2(d.getUTCMonth() + 1) + "-" + pad2(d.getUTCDate())
    + "T" + pad2(d.getUTCHours()) + ":" + pad2(d.getUTCMinutes())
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
    var times = sunTimes(lat, lon, midnight)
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
  var t = sunTimes(lat, lon, solarNoonMs(lon, nowMs) - DAY_MS / 2)
  if (t.riseMs !== null) return nowMs >= t.riseMs && nowMs < t.setMs
  // No crossing: up all day if it is up at noon.
  return 90 - Math.abs(lat - subsolarPoint(t.noonMs).lat) > HORIZON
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
    var noon = (t.riseMs + t.setMs) / 2
    if (noon < nowMs) continue
    var before = sunTimes(lat, lon, midnight - DAY_MS)
    var length = t.setMs - t.riseMs
    return {
      noonMs: noon,
      tomorrow: day === 1,
      daylightMs: length,
      changeMs: before.riseMs === null ? null : length - (before.setMs - before.riseMs)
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
