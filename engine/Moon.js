// The moon, computed on this machine: where it is, when it rises and sets,
// and its phase. No network.
//
// Positions follow Paul Schlyter's "How to compute planetary positions"
// (stjarnhimlen.se/comp/ppcomp.html): the moon's mean orbit plus its largest
// perturbation terms, good to a few arc-minutes, so moonrise and moonset land
// within a few minutes of almanac times.

var DEG = Math.PI / 180
var DAY_MS = 86400000

function rev(x) {
  return x - Math.floor(x / 360) * 360
}

// Days since 2000 Jan 0.0 UT, Schlyter's epoch.
function dayNumber(ms) {
  return ms / DAY_MS + 2440587.5 - 2451543.5
}

// The sun's ecliptic longitude and mean longitude, degrees.
function sunLongitude(d) {
  var w = 282.9404 + 4.70935e-5 * d
  var e = 0.016709 - 1.151e-9 * d
  var M = rev(356.0470 + 0.9856002585 * d)
  var E = M + e / DEG * Math.sin(M * DEG) * (1 + e * Math.cos(M * DEG))
  var xv = Math.cos(E * DEG) - e
  var yv = Math.sqrt(1 - e * e) * Math.sin(E * DEG)
  var v = Math.atan2(yv, xv) / DEG
  return { lon: rev(v + w), mean: rev(M + w), M: M }
}

// The moon's geocentric ecliptic longitude and latitude (degrees) and
// distance (Earth radii).
function moonEcliptic(d) {
  var N = rev(125.1228 - 0.0529538083 * d)
  var i = 5.1454
  var w = rev(318.0634 + 0.1643573223 * d)
  var a = 60.2666
  var e = 0.054900
  var M = rev(115.3654 + 13.0649929509 * d)

  var E = M + e / DEG * Math.sin(M * DEG) * (1 + e * Math.cos(M * DEG))
  for (var k = 0; k < 5; k++)
    E = E - (E - e / DEG * Math.sin(E * DEG) - M) / (1 - e * Math.cos(E * DEG))

  var xv = a * (Math.cos(E * DEG) - e)
  var yv = a * Math.sqrt(1 - e * e) * Math.sin(E * DEG)
  var v = Math.atan2(yv, xv) / DEG
  var r = Math.sqrt(xv * xv + yv * yv)

  var vw = (v + w) * DEG
  var xh = r * (Math.cos(N * DEG) * Math.cos(vw) - Math.sin(N * DEG) * Math.sin(vw) * Math.cos(i * DEG))
  var yh = r * (Math.sin(N * DEG) * Math.cos(vw) + Math.cos(N * DEG) * Math.sin(vw) * Math.cos(i * DEG))
  var zh = r * Math.sin(vw) * Math.sin(i * DEG)
  var lon = Math.atan2(yh, xh) / DEG
  var lat = Math.atan2(zh, Math.sqrt(xh * xh + yh * yh)) / DEG

  var sun = sunLongitude(d)
  var Ms = sun.M
  var Lm = N + w + M
  var D = Lm - sun.mean
  var F = Lm - N
  function s(x) { return Math.sin(x * DEG) }
  function c(x) { return Math.cos(x * DEG) }
  lon += -1.274 * s(M - 2 * D) + 0.658 * s(2 * D) - 0.186 * s(Ms)
    - 0.059 * s(2 * M - 2 * D) - 0.057 * s(M - 2 * D + Ms) + 0.053 * s(M + 2 * D)
    + 0.046 * s(2 * D - Ms) + 0.041 * s(M - Ms) - 0.035 * s(D)
    - 0.031 * s(M + Ms) - 0.015 * s(2 * F - 2 * D) + 0.011 * s(M - 4 * D)
  lat += -0.173 * s(F - 2 * D) - 0.055 * s(M - F - 2 * D) - 0.046 * s(M + F - 2 * D)
    + 0.033 * s(F + 2 * D) + 0.017 * s(2 * M + F)
  r += -0.58 * c(M - 2 * D) - 0.46 * c(2 * D)

  return { lon: rev(lon), lat: lat, r: r, sun: sun }
}

// The moon's geocentric altitude above the horizon at a place, degrees, and
// the altitude its rise and set are measured against (upper limb on the
// horizon with refraction, corrected for its parallax).
function moonAltitude(ms, latitude, longitude) {
  var d = dayNumber(ms)
  var m = moonEcliptic(d)
  var ecl = (23.4393 - 3.563e-7 * d) * DEG
  var xe = Math.cos(m.lat * DEG) * Math.cos(m.lon * DEG)
  var ye = Math.cos(m.lat * DEG) * Math.sin(m.lon * DEG)
  var ze = Math.sin(m.lat * DEG)
  var yq = ye * Math.cos(ecl) - ze * Math.sin(ecl)
  var zq = ye * Math.sin(ecl) + ze * Math.cos(ecl)
  var ra = Math.atan2(yq, xe) / DEG
  var dec = Math.atan2(zq, Math.sqrt(xe * xe + yq * yq)) / DEG

  var ut = ((ms % DAY_MS) + DAY_MS) % DAY_MS / 3600000
  var lst = m.sun.mean + 180 + ut * 15 + longitude
  var ha = (lst - ra) * DEG
  var alt = Math.asin(Math.sin(latitude * DEG) * Math.sin(dec * DEG)
    + Math.cos(latitude * DEG) * Math.cos(dec * DEG) * Math.cos(ha)) / DEG
  var parallax = Math.asin(1 / m.r) / DEG
  // Hour angle wrapped to -180..180 degrees: 0 when the moon crosses the
  // meridian, at its highest.
  var hourAngle = ((lst - ra) % 360 + 540) % 360 - 180
  return { alt: alt, horizon: 0.7275 * parallax - 0.5667, hourAngle: hourAngle, dec: dec }
}

// The moon's path over a place, for asking about many instants near each
// other. Solving its orbit is slow (seconds in all, in a phone's interpreter),
// but it moves smoothly, so this solves it every three hours, as needed, and
// fits a cubic between. That is within a few thousandths of a degree.
//   hourAngle(ms): as moonAltitude's
//   above(ms): height above the rise/set horizon, degrees, positive while up
var TRACK_MS = 3 * 3600000

function moonTrack(latitude, longitude) {
  var sinLat = Math.sin(latitude * DEG)
  var cosLat = Math.cos(latitude * DEG)
  var nodes = {}
  function node(k) {
    return nodes[k] || (nodes[k] = moonAltitude(k * TRACK_MS, latitude, longitude))
  }
  function wrap(degrees) { return ((degrees % 360) + 540) % 360 - 180 }
  function at(ms) {
    var k = Math.floor(ms / TRACK_MS)
    var f = ms / TRACK_MS - k
    var a = node(k - 1), b = node(k), c = node(k + 1), d = node(k + 2)
    var wa = -f * (f - 1) * (f - 2) / 6
    var wb = (f + 1) * (f - 1) * (f - 2) / 2
    var wc = -(f + 1) * f * (f - 2) / 2
    var wd = (f + 1) * f * (f - 1) / 6
    var h = b.hourAngle
    return {
      // From b's, so that passing 180 degrees doesn't jump.
      hourAngle: h + wa * wrap(a.hourAngle - h) + wc * wrap(c.hourAngle - h) + wd * wrap(d.hourAngle - h),
      dec: (wa * a.dec + wb * b.dec + wc * c.dec + wd * d.dec) * DEG,
      horizon: wa * a.horizon + wb * b.horizon + wc * c.horizon + wd * d.horizon
    }
  }
  return {
    hourAngle: function(ms) { return wrap(at(ms).hourAngle) },
    above: function(ms) {
      var p = at(ms)
      return Math.asin(sinLat * Math.sin(p.dec) + cosLat * Math.cos(p.dec) * Math.cos(p.hourAngle * DEG)) / DEG - p.horizon
    }
  }
}

// Every moonrise and moonset between two instants, oldest first, each
// { kind: "moonrise" | "moonset", at }. Scans in 10-minute steps and narrows
// each crossing to a few seconds.
function moonEvents(latitude, longitude, fromMs, toMs) {
  var lat = parseFloat(latitude)
  var lon = parseFloat(longitude)
  if (!isFinite(lat) || !isFinite(lon) || !(toMs > fromMs)) return []
  var above = moonTrack(lat, lon).above
  var step = 10 * 60000
  var events = []
  var t0 = fromMs
  var h0 = above(t0)
  for (var t1 = fromMs + step; t1 <= toMs; t1 += step) {
    var h1 = above(t1)
    if ((h0 < 0) !== (h1 < 0)) {
      var lo = t0, hi = t1, hlo = h0
      for (var k = 0; k < 12; k++) {
        var mid = (lo + hi) / 2
        var hm = above(mid)
        if ((hm < 0) === (hlo < 0)) { lo = mid; hlo = hm } else hi = mid
      }
      events.push({ kind: h1 >= 0 ? "moonrise" : "moonset", at: Math.round((lo + hi) / 2) })
    }
    t0 = t1
    h0 = h1
  }
  return events
}

// Position through the lunation, 0 new, 0.25 first quarter, 0.5 full, 0.75
// last quarter, and the lit fraction of the disc.
function phase(ms) {
  var m = moonEcliptic(dayNumber(ms))
  var age = rev(m.lon - m.sun.lon) / 360
  var elongation = Math.acos(Math.cos((m.lon - m.sun.lon) * DEG) * Math.cos(m.lat * DEG))
  return { age: age, illumination: (1 - Math.cos(elongation)) / 2 }
}

// The next instant after `ms` the moon reaches `target` age (0 new, 0.5
// full), to within a minute.
function nextPhase(ms, target) {
  // Aim for it at the average pace, then correct the aim by what is left.
  function left(t) { return rev((target - phase(t).age) * 360) }
  var pace = 360 / SYNODIC_MS
  var t = ms + left(ms) / pace
  for (var k = 0; k < 7; k++) {
    var miss = left(t)
    if (miss > 180) miss -= 360
    t += miss / pace
    if (Math.abs(miss / pace) < 5000) break
  }
  // Aiming from just before or after one can land on the wrong side of ms.
  if (t <= ms) return nextPhase(ms + DAY_MS, target)
  return Math.round(t)
}

// The moon wave over a window shared with the sun chart: { windowStart,
// windowEnd, nowFraction, events, markers, samples }. samples are 0..1
// fractions of the height above the horizon, positive while up, scaled by the
// window's largest swing. `clock(ms)` formats a crossing's clock time and
// `when(ms)` its "in 2h" / "3h ago".
var SAMPLES = 120

function moonCurve(latitude, longitude, events, windowStart, windowEnd, nowMs, clock, when) {
  var lat = parseFloat(latitude)
  var lon = parseFloat(longitude)
  var span = windowEnd - windowStart
  if (!isFinite(lat) || !isFinite(lon) || !(span > 0)) return null

  var above = moonTrack(lat, lon).above
  var heights = []
  var swing = 0
  for (var s = 0; s <= SAMPLES; s++) {
    var h = above(windowStart + s / SAMPLES * span)
    heights.push(h)
    swing = Math.max(swing, Math.abs(h))
  }
  var samples = heights.map(function(h) { return swing > 0 ? h / swing : 0 })

  var prev = null
  var next = null
  for (var i = 0; i < events.length; i++) {
    if (events[i].at <= nowMs) prev = events[i]
    else if (!next) next = events[i]
  }
  var markers = []
  for (var j = 0; j < events.length; j++) {
    var e = events[j]
    if (e.at < windowStart || e.at > windowEnd) continue
    var role = e === prev ? "prev" : (e === next ? "next" : "context")
    markers.push({
      kind: e.kind,
      clock: clock(e.at),
      when: when(e.at),
      role: role,
      fraction: (e.at - windowStart) / span
    })
  }
  return {
    windowStart: windowStart,
    windowEnd: windowEnd,
    nowFraction: (nowMs - windowStart) / span,
    events: events,
    markers: markers,
    samples: samples
  }
}

// A curve's height at a fraction of its window, from its samples.
function sampledHeight(curve, fraction) {
  if (!curve || !curve.samples) return 0
  var f = Math.max(0, Math.min(1, Number(fraction))) * SAMPLES
  var i = Math.min(SAMPLES - 1, Math.floor(f))
  var t = f - i
  return curve.samples[i] * (1 - t) + curve.samples[i + 1] * t
}

// The next lunar noon after `ms`: the moon crossing the meridian, at its
// highest for the day (as solar noon is for the sun). To within a few
// seconds; null with no place.
function nextTransit(ms, latitude, longitude) {
  var lat = parseFloat(latitude)
  var lon = parseFloat(longitude)
  if (!isFinite(lat) || !isFinite(lon)) return null
  var ha = moonTrack(lat, lon).hourAngle
  // The moon turns through about 14.49 degrees an hour. Aim for the next
  // zero, then correct the aim by what is left.
  var t = ms + (360 - ha(ms)) % 360 / 14.49 * 3600000
  for (var k = 0; k < 4; k++) t -= ha(t) / 14.49 * 3600000
  // Aiming from just before a transit can land a touch early.
  if (t < ms) return nextTransit(ms + 3600000, lat, lon)
  return Math.round(t)
}

// Every new and full moon between two instants, oldest first:
// [{ kind: "new" | "full", at }].
function principalPhases(fromMs, toMs) {
  var out = []
  var targets = [["new", 0], ["full", 0.5]]
  for (var i = 0; i < targets.length; i++) {
    var t = fromMs
    while (true) {
      var at = nextPhase(t, targets[i][1])
      if (at === null || at > toMs) break
      out.push({ kind: targets[i][0], at: at })
      t = at + 86400000
    }
  }
  out.sort(function(a, b) { return a.at - b.at })
  return out
}

// "8 days" a while off, "1d 5h" within two days, "5h 20m" within a day,
// "12m".
function until(ms) {
  var minutes = Math.max(0, Math.round(ms / 60000))
  var d = Math.floor(minutes / 1440)
  var h = Math.floor(minutes % 1440 / 60)
  var m = minutes % 60
  if (minutes >= 2 * 1440) return Math.round(minutes / 1440) + " days"
  if (d > 0) return d + "d " + h + "h"
  if (h > 0) return h + "h " + m + "m"
  return m + "m"
}

// The cycle view's line: "53% · 8 days until new moon", from the lit
// fraction and the next of Moon.principalPhases after now.
function cycleLine(illumination, phases, nowMs) {
  var line = Math.round(illumination * 100) + "%"
  for (var i = 0; i < phases.length; i++) {
    if (phases[i].at > nowMs)
      return line + " \u00b7 " + until(phases[i].at - nowMs) + " until " + phases[i].kind + " moon"
  }
  return line
}

// One lunation as a wave, for the moon's third view: full moon at the peaks,
// new moon in the troughs, the quarters on the horizon. The window is a
// synodic month centred on now, slid by `shiftMs`. Markers carry their own
// text, the date (`date(ms)`, e.g. "Nov 24"), and sit under a peak or over a
// trough.
var SYNODIC_MS = 29.530588853 * 86400000
// How far either side of the hour to keep rises and sets, and new and full
// moons. Matches a scrub of Sun.SCRUB_REACH chart widths.
var EVENT_PAD_MS = 8 * 86400000
var PHASE_PAD_MS = 150 * 86400000

function cycleCurve(nowMs, shiftMs, phases, date) {
  var start = nowMs - SYNODIC_MS / 2 + (Number(shiftMs) || 0)
  var end = start + SYNODIC_MS
  // The age moves smoothly, so it is worked out once a day, and a cubic
  // fitted between. ages[i] is for day i - 1, counting on past 1.
  var ages = []
  for (var n = 0; n <= Math.ceil(SYNODIC_MS / DAY_MS) + 2; n++) {
    var age = phase(start + (n - 1) * DAY_MS).age
    while (n > 0 && age < ages[n - 1]) age += 1
    ages.push(age)
  }
  var samples = []
  for (var s = 0; s <= SAMPLES; s++) {
    var day = s / SAMPLES * SYNODIC_MS / DAY_MS
    var i0 = Math.floor(day)
    var f = day - i0
    var at = -f * (f - 1) * (f - 2) / 6 * ages[i0] + (f + 1) * (f - 1) * (f - 2) / 2 * ages[i0 + 1]
      - (f + 1) * f * (f - 2) / 2 * ages[i0 + 2] + (f + 1) * f * (f - 1) / 6 * ages[i0 + 3]
    samples.push(-Math.cos(2 * Math.PI * at))
  }
  var markers = []
  for (var i = 0; i < phases.length; i++) {
    var p = phases[i]
    if (p.at < start || p.at > end) continue
    markers.push({
      kind: p.kind,
      text: date(p.at),
      place: p.kind === "full" ? "peak" : "trough",
      role: p.at > nowMs ? "next" : "context",
      fraction: (p.at - start) / SYNODIC_MS
    })
  }
  return {
    windowStart: start,
    windowEnd: end,
    nowFraction: (nowMs - start) / SYNODIC_MS,
    events: [],
    markers: markers,
    samples: samples
  }
}

if (typeof module !== "undefined") {
  module.exports = {
    moonAltitude: moonAltitude,
    moonEvents: moonEvents,
    phase: phase,
    nextPhase: nextPhase,
    moonCurve: moonCurve,
    sampledHeight: sampledHeight,
    principalPhases: principalPhases,
    until: until,
    cycleLine: cycleLine,
    nextTransit: nextTransit,
    cycleCurve: cycleCurve,
    SYNODIC_MS: SYNODIC_MS,
    EVENT_PAD_MS: EVENT_PAD_MS,
    PHASE_PAD_MS: PHASE_PAD_MS
  }
}
