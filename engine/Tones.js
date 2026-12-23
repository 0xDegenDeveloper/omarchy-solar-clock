// What colors suit a moment: the sky's by how high the sun is, and the year's
// by its season. Only names and amounts; each app keeps the colors.

// As in Seasons.js: these are already there wherever the files share a scope.
if (typeof module !== "undefined") {
  var subsolarPoint = require("./Astro.js").subsolarPoint
}

var TONE_DAY_MS = 86400000

function toneEase(t) {
  var x = Math.min(1, Math.max(0, t))
  return x * x * (3 - 2 * x)
}

// The sun's height in degrees, without refraction.
function sunAltitude(lat, lon, ms) {
  var rad = Math.PI / 180
  var s = subsolarPoint(ms)
  return Math.asin(Math.max(-1, Math.min(1, Math.sin(lat * rad) * Math.sin(s.lat * rad)
    + Math.cos(lat * rad) * Math.cos(s.lat * rad) * Math.cos((lon - s.lon) * rad)))) / rad
}

// The sky at `ms`: `from` is "rise" or "set", whichever the sun is on the side
// of, `to` is "day" or "night", and `t` how far from one to the other. It gets
// all the way there by noon and midnight however low the sun stays, so that
// one's colors never jump to the other's. A sun that stays up is all day.
function skyTone(lat, lon, ms) {
  var height = sunAltitude(lat, lon, ms)
  var north = subsolarPoint(ms).lat
  var top = 90 - Math.abs(lat - north)
  var bottom = Math.abs(lat + north) - 90
  var from = sunAltitude(lat, lon, ms + 60000) > height ? "rise" : "set"
  if (bottom >= 0 || top <= 0) return { from: from, to: top > 0 ? "day" : "night", t: 1 }
  // Of the way up to 21 degrees, or down to 19, or as far as it goes.
  var way = height > 0 ? height / Math.min(21, top) : height / Math.max(-19, bottom)
  return { from: from, to: height > 0 ? "day" : "night", t: toneEase((way - 0.25) / 0.72) }
}

function skyTones(lat, lon, startMs, endMs, count) {
  var out = []
  for (var i = 0; i <= count; i++) out.push(skyTone(lat, lon, startMs + (endMs - startMs) * i / count))
  return out
}

var SEASON_NAMES = ["winter", "spring", "summer", "fall"]
// Where in the calendar year each starts; they are not quite the same length.
var SEASON_STARTS = [-0.028, 0.215, 0.469, 0.726, 0.972, 1.215]

function seasonsSince(year) {
  var i = SEASON_STARTS.length - 2
  while (i > 0 && SEASON_STARTS[i] > year) i--
  return i + (year - SEASON_STARTS[i]) / (SEASON_STARTS[i + 1] - SEASON_STARTS[i])
}

// The calendar year's colors. A season has its own from the start, and gives
// way to the next one's near its end.
function yearTones(lat, count) {
  var out = []
  for (var i = 0; i <= count; i++) {
    // In seasons since the December solstice before.
    var at = seasonsSince(i / count) + (lat < 0 ? 2 : 0)
    var whole = Math.floor(at)
    out.push({ from: SEASON_NAMES[whole % 4], to: SEASON_NAMES[(whole + 1) % 4], t: toneEase((at - whole - 0.65) / 0.35) })
  }
  return out
}

// The March equinox, June solstice, September equinox and December solstice.
function seasonTurns(year) {
  function crossing(guess, sign) {
    var a = guess - 5 * TONE_DAY_MS
    var b = guess + 5 * TONE_DAY_MS
    while (b - a > 60000) {
      var mid = (a + b) / 2
      if (sign(mid)) b = mid
      else a = mid
    }
    return Math.round((a + b) / 2)
  }
  function north(ms) { return subsolarPoint(ms).lat }
  function rising(ms) { return north(ms + TONE_DAY_MS / 2) > north(ms - TONE_DAY_MS / 2) }
  return [
    crossing(Date.UTC(year, 2, 20, 12), function(ms) { return north(ms) > 0 }),
    crossing(Date.UTC(year, 5, 21, 12), function(ms) { return !rising(ms) }),
    crossing(Date.UTC(year, 8, 22, 12), function(ms) { return north(ms) < 0 }),
    crossing(Date.UTC(year, 11, 21, 12), rising)
  ]
}

// Which season it is where `lat` is, by the calendar day it turns on:
// { name, day, days, left, next, line }, as in day 3 of 89.
function seasonNow(lat, nowMs, offsetSeconds) {
  var shift = (Number(offsetSeconds) || 0) * 1000
  function dayOf(ms) { return Math.floor((ms + shift) / TONE_DAY_MS) }
  var year = new Date(nowMs + shift).getUTCFullYear()
  var turns = [seasonTurns(year - 1)[3]].concat(seasonTurns(year), [seasonTurns(year + 1)[0]]).map(dayOf)
  var today = dayOf(nowMs)
  var i = turns.length - 2
  while (i > 0 && turns[i] > today) i--
  function named(n) { return SEASON_NAMES[(n + (lat < 0 ? 2 : 0)) % 4] }
  function capital(text) { return text.charAt(0).toUpperCase() + text.slice(1) }
  var left = turns[i + 1] - today
  var next = named(i + 1)
  return {
    name: capital(named(i)),
    day: today - turns[i] + 1,
    days: turns[i + 1] - turns[i],
    left: left,
    next: next,
    line: left === 1 ? capital(next) + " starts tomorrow" : left + " days until " + next
  }
}

if (typeof module !== "undefined") {
  module.exports = {
    skyTone: skyTone,
    skyTones: skyTones,
    yearTones: yearTones,
    seasonTurns: seasonTurns,
    seasonNow: seasonNow
  }
}
