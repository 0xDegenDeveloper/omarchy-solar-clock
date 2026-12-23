// Sunrise and sunset for the Sun widget, from a daily report (Astro.js
// localReport, in the Open-Meteo daily shape): instants in the location's zone, the bar's next-event label, and
// the day/night wave the popup draws.

// Report sunrise/sunset values are naive local times ("2026-11-10T06:47")
// in the location's zone. utc_offset_seconds turns that clock time
// into an instant. Without an offset, fall back to the machine's local zone.
function parseLocationInstant(iso, utcOffsetSeconds) {
  var match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(String(iso || ""))
  if (!match) return NaN
  var offset = Number(utcOffsetSeconds)
  if (!isFinite(offset)) {
    var parsed = Date.parse(String(iso))
    return isNaN(parsed) ? NaN : parsed
  }
  return Date.UTC(+match[1], +match[2] - 1, +match[3], +match[4], +match[5]) - offset * 1000
}

// 12-hour clock with AM/PM. Midnight is 12:00 AM and noon is 12:00 PM.
// The hour has no leading zero, matching the bar clock's "h:mm AP".
function clockFromIso(iso) {
  var match = /T(\d{2}):(\d{2})/.exec(String(iso || ""))
  if (!match) return ""
  var hour = +match[1]
  var suffix = hour < 12 ? "AM" : "PM"
  var hour12 = hour % 12
  if (hour12 === 0) hour12 = 12
  return hour12 + ":" + match[2] + " " + suffix
}

// Wherever `offsetSeconds` is asked for, here and in Astro.js, it can be a
// number or a function from an instant to its offset, for a place whose
// clocks change. This is the offset at `ms`, either way.
function offsetAt(offsetSeconds, ms) {
  return typeof offsetSeconds === "function" ? offsetSeconds(ms) : offsetSeconds
}

// Such a function, from plain numbers, so any language can ask for it:
// offsetSchedule(-18000, changeMs, -14400) is -5 hours until changeMs and -4
// from then on. More changes follow in pairs, oldest first; none is fine.
function offsetSchedule(firstOffset) {
  var list = Array.prototype.slice.call(arguments, 1)
  return function(ms) {
    var offset = firstOffset
    for (var i = 0; i + 1 < list.length && ms >= list[i]; i += 2) offset = list[i + 1]
    return offset
  }
}

// An event's label. The report's times are in one offset; with `offset_at`
// the clock is the one that shows when it happens.
function eventClock(report, iso, at) {
  return report.offset_at ? clockFromMs(at, offsetAt(report.offset_at, at)) : clockFromIso(iso)
}

function eventDay(report, iso, at) {
  return report.offset_at ? locationDay(at, report.offset_at) : dayFromIso(iso)
}

// The next sunrise or sunset still ahead of nowMs. A missing time (polar day
// or night) is skipped. After today's sunset this returns tomorrow's sunrise
// when the report includes it.
function upcomingSunEvent(dailyForecastReport, nowMs) {
  var daily = dailyForecastReport && dailyForecastReport.daily
  if (!daily) return null
  var rises = daily.sunrise || []
  var sets = daily.sunset || []
  var count = Math.max(rises.length, sets.length)
  if (!count) return null

  var offset = dailyForecastReport.utc_offset_seconds
  var now = typeof nowMs === "number" && isFinite(nowMs) ? nowMs : Date.now()
  for (var i = 0; i < count; i++) {
    var riseAt = parseLocationInstant(rises[i], offset)
    var setAt = parseLocationInstant(sets[i], offset)
    if (!isNaN(riseAt) && now < riseAt)
      return { kind: "sunrise", clock: eventClock(dailyForecastReport, rises[i], riseAt), at: riseAt }
    if (!isNaN(setAt) && now < setAt)
      return { kind: "sunset", clock: eventClock(dailyForecastReport, sets[i], setAt), at: setAt }
  }
  return null
}

function sunBarLabel(dailyForecastReport, nowMs) {
  var event = upcomingSunEvent(dailyForecastReport, nowMs)
  if (!event || !event.clock) return ""
  return (event.kind === "sunrise" ? "\u2191 " : "\u2193 ") + event.clock
}

function formatSpan(ms) {
  var minutes = Math.max(0, Math.round(Math.abs(Number(ms) || 0) / 60000))
  if (minutes <= 0) return "0m"
  var hours = Math.floor(minutes / 60)
  var mins = minutes % 60
  if (hours <= 0) return mins + "m"
  if (mins === 0) return hours + "h"
  return hours + "h " + mins + "m"
}

// "in 7h 56m" while the event is ahead, "5h 44m ago" once it has passed.
function relativeWhen(ms, future) {
  if (formatSpan(ms) === "0m") return "now"
  return future ? "in " + formatSpan(ms) : formatSpan(ms) + " ago"
}

// Every sunrise and sunset in the report, oldest first. Missing polar
// times are skipped. Instants use the location's utc offset. `day` is the
// location's calendar date, taken from the naive ISO rather than the machine.
function sunTimeline(dailyForecastReport) {
  var daily = dailyForecastReport && dailyForecastReport.daily
  if (!daily) return []
  var offset = dailyForecastReport.utc_offset_seconds
  var rises = daily.sunrise || []
  var sets = daily.sunset || []
  var count = Math.max(rises.length, sets.length)
  var events = []
  for (var i = 0; i < count; i++) {
    var riseAt = parseLocationInstant(rises[i], offset)
    var setAt = parseLocationInstant(sets[i], offset)
    if (!isNaN(riseAt)) events.push({ kind: "sunrise", at: riseAt, clock: eventClock(dailyForecastReport, rises[i], riseAt), day: eventDay(dailyForecastReport, rises[i], riseAt) })
    if (!isNaN(setAt)) events.push({ kind: "sunset", at: setAt, clock: eventClock(dailyForecastReport, sets[i], setAt), day: eventDay(dailyForecastReport, sets[i], setAt) })
  }
  events.sort(function(a, b) { return a.at - b.at })
  return events
}

function dayFromIso(iso) {
  var match = /^(\d{4}-\d{2}-\d{2})/.exec(String(iso || ""))
  return match ? match[1] : ""
}

// Calendar date at the location. With a number for the offset, the night the
// clocks change is an hour off.
function locationDay(ms, utcOffsetSeconds) {
  var offset = Number(offsetAt(utcOffsetSeconds, ms))
  if (!isFinite(offset)) offset = 0
  return new Date(ms + offset * 1000).toISOString().slice(0, 10)
}

// Hours of curve kept outside the first and last crossing. The labels sit
// beside each crossing, so the outer ones need this much room to stay on the
// card without sliding over the wave.
var SUN_CHART_PAD_MS = 4.5 * 60 * 60 * 1000
var DAY_LONG_MS = 24 * 60 * 60 * 1000

// Signed height of the sun's path. +1 is the middle of the day, -1 is the
// middle of the night, 0 is the horizon. Each day and each night is one
// half-turn of a sine, so the wave crosses zero at the real sunrise and
// sunset and peaks at the middle of that lobe, not at 12:00. A single 24h
// sine would cross zero every 12 hours and miss those events except at the
// equinox. The turn's speed at a crossing is shared by the two lobes that
// meet there (the harmonic mean of π over each lobe's length), so the
// tangent continues through the horizon. Equal day and night keep a constant
// speed, and the lobe is an ordinary sine.
function crossingRate(events, index) {
  var here = events[index]
  var left = 0
  var right = 0
  if (index > 0 && events[index - 1].kind !== here.kind)
    left = here.at - events[index - 1].at
  if (index + 1 < events.length && events[index + 1].kind !== here.kind)
    right = events[index + 1].at - here.at
  if (left > 0 && right > 0) return 2 * Math.PI / (left + right)
  if (left > 0) return Math.PI / left
  if (right > 0) return Math.PI / right
  return 0
}

// Phase of one lobe, 0 at its start and π at its end, π/2 at its middle.
// w0 and w1 are d(phase)/d(u) at the ends. Both equal to π is a straight
// half-turn, sin(π u).
function solarPhase(u, w0, w1) {
  if (Math.abs(w0 - Math.PI) < 1e-9 && Math.abs(w1 - Math.PI) < 1e-9) return Math.PI * u
  var p = Math.PI - w0
  var q = w1 - w0
  var u2 = u * u
  var u3 = u2 * u
  var u4 = u2 * u2
  return w0 * u + (10 * p + 6 * q) * u3 + (-15 * p - 23 * q) * u4 + (6 * p + 27 * q) * u4 * u + (-10 * q) * u3 * u3
}

function solarHeight(curve, fraction) {
  if (!curve || !curve.events) return 0
  var span = curve.windowEnd - curve.windowStart
  if (!(span > 0)) return 0
  var t = curve.windowStart + Number(fraction) * span
  var events = curve.events
  var prevIndex = -1
  var nextIndex = -1
  for (var i = 0; i < events.length; i++) {
    if (events[i].at <= t) prevIndex = i
    else if (nextIndex < 0) nextIndex = i
  }
  if (prevIndex < 0 || nextIndex < 0) return 0
  var prev = events[prevIndex]
  var next = events[nextIndex]
  if (prev.kind === next.kind) return 0
  var gap = next.at - prev.at
  if (!(gap > 0)) return 0
  var u = (t - prev.at) / gap
  var wave = Math.sin(solarPhase(u, crossingRate(events, prevIndex) * gap, crossingRate(events, nextIndex) * gap))
  if (Math.abs(wave) < 1e-9) return 0
  return prev.kind === "sunrise" ? wave : -wave
}

// About 30 hours of a skewed sine: three hours of approach, one solar day,
// three hours of departure. Before sunrise the slice is yesterday's sunset
// through today's sunset. From sunrise on it is today's sunrise through
// tomorrow's sunrise. The slice changes at sunrise.
// How far one drag or scroll can slide the chart, in chart widths. Letting go
// eases back to now. Four widths is a few days on the sun and moon, and about
// four months on the lunar cycle: far enough that a long swipe does not hit a
// wall, and still inside the days the report computes.
var SCRUB_REACH = 4

// Whether a day and a night, in either order, start at events[start]. One as
// long as 24 hours is a polar one.
function wholeSlice(events, start) {
  if (start < 0 || start + 2 >= events.length) return false
  for (var i = start; i < start + 2; i++) {
    if (events[i].kind === events[i + 1].kind || events[i + 1].at - events[i].at >= DAY_LONG_MS) return false
  }
  return true
}

// `shiftMs` slides the window along the timeline (negative is earlier) while
// now stays now: the dot, the prev/next roles and the "ago/in" spans are
// still measured from now, and the dot may leave the window.
function daylightCurve(dailyForecastReport, nowMs, shiftMs) {
  var now = typeof nowMs === "number" && isFinite(nowMs) ? nowMs : Date.now()
  var events = sunTimeline(dailyForecastReport)
  if (!events.length || !dailyForecastReport) return null

  var after = 0
  while (after < events.length && events[after].at <= now) after++
  // Go by what comes next, not by the calendar: near the polar circles the
  // sun can set after midnight, leaving a date with no sunset or with two.
  // From sunrise until midnight the slice starts at the last sunrise. After
  // midnight it starts at the last sunset.
  var next = events[after]
  if (!next) return null
  var offset = dailyForecastReport.offset_at || dailyForecastReport.utc_offset_seconds
  var back = next.kind === "sunrise" && locationDay(next.at, offset) !== locationDay(now, offset) ? 2 : 1
  // On the last day before a polar night or midnight sun only the slice
  // behind is whole; on the first day after, only the one ahead.
  var start = after - back
  if (!wholeSlice(events, start)) start = after - (3 - back)
  if (!wholeSlice(events, start)) return null
  var anchorStart = events[start]
  var anchorEnd = events[start + 2]
  var prev = events[after - 1]

  var windowStart = anchorStart.at - SUN_CHART_PAD_MS
  var windowEnd = anchorEnd.at + SUN_CHART_PAD_MS
  var span = windowEnd - windowStart
  if (!(span > 0) || now < windowStart || now > windowEnd) return null
  var limit = span * SCRUB_REACH
  var shift = Math.max(-limit, Math.min(limit, Number(shiftMs) || 0))
  windowStart += shift
  windowEnd += shift

  var markers = []
  for (var m = 0; m < events.length; m++) {
    var event = events[m]
    if (event.at < windowStart || event.at > windowEnd) continue
    var role = "context"
    if (event.at === prev.at && event.kind === prev.kind) role = "prev"
    else if (event.at === next.at && event.kind === next.kind) role = "next"
    markers.push({
      kind: event.kind,
      clock: event.clock,
      // "in 2h 5m" / "3h 10m ago", shown instead of the clock when the chart is clicked.
      when: relativeWhen(event.at - now, event.at > now),
      role: role,
      fraction: (event.at - windowStart) / span
    })
  }
  if (markers.length < 2) return null

  return {
    windowStart: windowStart,
    windowEnd: windowEnd,
    nowFraction: (now - windowStart) / span,
    events: events.map(function(event) { return { kind: event.kind, at: event.at } }),
    markers: markers
  }
}

// The window to draw the moon in: { windowStart, windowEnd, nowFraction }.
// It is daylightCurve's, so the two views line up. In polar night and
// midnight sun, when that is null, it is as wide a window with now in the
// middle. `shiftMs` slides it the same way. null only without a report.
function chartWindow(dailyForecastReport, nowMs, shiftMs) {
  if (!dailyForecastReport) return null
  var now = typeof nowMs === "number" && isFinite(nowMs) ? nowMs : Date.now()
  var curve = daylightCurve(dailyForecastReport, now, shiftMs)
  if (curve) return { windowStart: curve.windowStart, windowEnd: curve.windowEnd, nowFraction: curve.nowFraction }
  var span = DAY_LONG_MS + 2 * SUN_CHART_PAD_MS
  var limit = span * SCRUB_REACH
  var start = now - span / 2 + Math.max(-limit, Math.min(limit, Number(shiftMs) || 0))
  return { windowStart: start, windowEnd: start + span, nowFraction: (now - start) / span }
}

// The bar icon's hover text: "Sunset @ 4:48 PM, 1h 02m". Hours as they
// are, minutes always two digits.
function tooltip(event, nowMs) {
  if (!event || !event.clock) return ""
  var minutes = Math.max(0, Math.round((event.at - nowMs) / 60000))
  function two(n) { return (n < 10 ? "0" : "") + n }
  return (event.kind === "sunrise" ? "Sunrise" : "Sunset") + " @ " + event.clock
    + ", " + Math.floor(minutes / 60) + "h " + two(minutes % 60) + "m"
}

// "6:56 AM" for an instant, in the zone `offsetSeconds` east of UTC.
function clockFromMs(ms, offsetSeconds) {
  var d = new Date(ms + (Number(offsetAt(offsetSeconds, ms)) || 0) * 1000)
  var hour = d.getUTCHours()
  var minutes = d.getUTCMinutes()
  var hour12 = hour % 12 === 0 ? 12 : hour % 12
  return hour12 + ":" + (minutes < 10 ? "0" : "") + minutes + " " + (hour < 12 ? "AM" : "PM")
}

// "1m 4s", "52s", "2h 3m" for a duration, rounded to the second.
function formatDuration(ms) {
  var seconds = Math.round(Math.abs(Number(ms) || 0) / 1000)
  var h = Math.floor(seconds / 3600)
  var m = Math.floor(seconds % 3600 / 60)
  var sec = seconds % 60
  if (h > 0) return h + "h " + m + "m"
  if (m > 0) return sec ? m + "m " + sec + "s" : m + "m"
  return sec + "s"
}

// "today" or "tomorrow" (or "yesterday") for an instant, by the calendar in
// the zone `offsetSeconds` east of UTC; "" further off.
function dayWord(ms, nowMs, offsetSeconds) {
  var days = Math.round((Date.parse(locationDay(ms, offsetSeconds)) - Date.parse(locationDay(nowMs, offsetSeconds))) / 86400000)
  return days === 0 ? "today" : (days === 1 ? "tomorrow" : (days === -1 ? "yesterday" : ""))
}

// "Solar noon today 11:52 AM", from Astro.nextNoon; "Lunar noon tomorrow
// 1:12 AM" with `name` "Lunar" and the instant from Moon.nextTransit.
function noonLine(ms, nowMs, offsetSeconds, name) {
  if (ms === null || ms === undefined || !isFinite(ms)) return ""
  var word = dayWord(ms, nowMs, offsetSeconds)
  return (name || "Solar") + " noon " + (word ? word + " " : "") + clockFromMs(ms, offsetAt(offsetSeconds, ms))
}

// View 1's line: "7:08 PM now · Solar noon tomorrow 11:53 AM", or with
// `alt` "7:08 PM now · Solar noon in 16h 45m". `name` is "Solar" or "Lunar";
// `at` the noon's instant, or null for just the time now.
function nowLine(name, at, nowMs, offsetSeconds, alt) {
  var line = clockFromMs(nowMs, offsetAt(offsetSeconds, nowMs)) + " now"
  if (at === null || at === undefined || !isFinite(at)) return line
  var noonText = alt ? name + " noon " + relativeWhen(at - nowMs, true) : noonLine(at, nowMs, offsetSeconds, name)
  return line + " \u00b7 " + noonText
}

// How the day's length moved from the day before's, from Astro.nextNoon:
// "Day 1m 7s shorter than yesterday". The night moved the other way by as
// much.
function changeLine(noon) {
  if (!noon || noon.changeMs === null) return ""
  if (Math.round(noon.changeMs / 1000) === 0) return "Day as long as yesterday"
  return "Day " + formatDuration(noon.changeMs) + (noon.changeMs > 0 ? " longer" : " shorter") + " than yesterday"
}

// The whole days and nights inside a curve's window, for the chart's third
// view: [{ day, a, b, text }], `a` and `b` the fractions where it begins and
// ends and `text` its length, "9h 52m". A day or night cut off by the window's
// edge is left out.
function sections(curve) {
  if (!curve || !curve.events) return []
  var span = curve.windowEnd - curve.windowStart
  var out = []
  for (var i = 0; i + 1 < curve.events.length; i++) {
    var from = curve.events[i]
    var to = curve.events[i + 1]
    if (from.kind === to.kind) continue
    if (from.at < curve.windowStart || to.at > curve.windowEnd) continue
    var length = to.at - from.at
    var h = Math.floor(Math.round(length / 60000) / 60)
    var m = Math.round(length / 60000) % 60
    out.push({
      day: from.kind === "sunrise",
      a: (from.at - curve.windowStart) / span,
      b: (to.at - curve.windowStart) / span,
      text: h + "h " + (m < 10 ? "0" : "") + m + "m"
    })
  }
  return out
}

if (typeof module !== "undefined") {
  module.exports = {
    parseLocationInstant: parseLocationInstant,
    clockFromIso: clockFromIso,
    offsetAt: offsetAt,
    offsetSchedule: offsetSchedule,
    upcomingSunEvent: upcomingSunEvent,
    sunBarLabel: sunBarLabel,
    formatSpan: formatSpan,
    relativeWhen: relativeWhen,
    sunTimeline: sunTimeline,
    solarHeight: solarHeight,
    daylightCurve: daylightCurve,
    chartWindow: chartWindow,
    SCRUB_REACH: SCRUB_REACH,
    tooltip: tooltip,
    clockFromMs: clockFromMs,
    formatDuration: formatDuration,
    dayWord: dayWord,
    noonLine: noonLine,
    nowLine: nowLine,
    changeLine: changeLine,
    sections: sections
  }
}
