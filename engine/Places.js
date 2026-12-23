// Finding another place to look at the sun from. Offline first: cities.json,
// from GeoNames (CC BY 4.0) by tools/build-cities.py, is rows of [name, IANA
// zone, lat, lon, thousands of people]. Online, Open-Meteo's geocoder adds every other town, with its
// zone. A zone's UTC offset comes from `date` (tzdata on this machine), so a
// picked place's clock times need no network either.

// A time zone's name: words of letters, digits, _, + and -, with slashes
// between, the first starting with a letter. "America/Port-au-Prince".
var ZONE_ID = /^[a-z][\w+-]*(\/[\w+-]+)*$/i
var MAX_RESULTS = 6

function clean(text, max) {
  return String(text || "").trim().slice(0, max || 120)
}

// What JSON says, or null if it isn't any.
function readJson(raw) {
  try { return JSON.parse(raw) } catch (e) { return null }
}

function place(name, description, latitude, longitude, zone) {
  var lat = parseFloat(latitude)
  var lon = parseFloat(longitude)
  if (!isFinite(lat) || !isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) return null
  var id = clean(zone, 64)
  if (id !== "" && !ZONE_ID.test(id)) return null
  var label = clean(name)
  if (label === "") return null
  return { name: label, description: clean(description), latitude: lat, longitude: lon, zone: id }
}

// cities.json rows -> places, dropping any malformed row.
function parseCities(raw) {
  var rows = readJson(raw)
  if (!Array.isArray(rows)) return []
  var out = []
  for (var i = 0; i < rows.length; i++) {
    var r = rows[i]
    if (!Array.isArray(r)) continue
    var p = place(r[0], r[1], r[2], r[3], r[1])
    if (p) { p.rank = Number(r[4]) || 0; out.push(p) }
  }
  return out
}

// Offline matches for `query`: names starting with it first, then names
// containing it, bigger cities first within each. When no name does, the
// biggest city of each zone named like it, so "Fiji" and "Kiritimati" find one.
function searchCities(cities, query, limit) {
  var q = clean(query).toLowerCase()
  if (q.length < 1) return []
  var starts = []
  var contains = []
  for (var i = 0; i < cities.length; i++) {
    var name = cities[i].name.toLowerCase()
    var at = name.indexOf(q)
    if (at === 0) starts.push(cities[i])
    else if (at > 0) contains.push(cities[i])
  }
  function byRank(a, b) { return (b.rank || 0) - (a.rank || 0) }
  var found = starts.sort(byRank).concat(contains.sort(byRank))
  if (!found.length) {
    var seen = {}
    found = cities.slice().sort(byRank).filter(function(city) {
      var first = !seen[city.zone]
      seen[city.zone] = true
      return first && city.zone.replace(/^.*\//, "").replace(/_/g, " ").toLowerCase().indexOf(q) === 0
    })
  }
  return found.slice(0, limit || MAX_RESULTS)
}

function geocodeUrl(query) {
  var q = clean(query, 200)
  if (q.length < 2) return ""
  return "https://geocoding-api.open-meteo.com/v1/search?name=" + encodeURIComponent(q)
    + "&count=" + MAX_RESULTS + "&language=en&format=json"
}

// The geocoder's answer -> places, each described by the region and country it
// is in, leaving out one that only says its name again. Anything unreadable, or
// an entry that isn't a place, is dropped.
function parseGeocode(raw) {
  var answer = readJson(raw)
  var towns = answer && answer.results
  if (!Array.isArray(towns)) return []
  function townPlace(town) {
    if (!town) return null
    var within = ""
    if (town.admin1 && town.admin1 !== town.name) within = town.admin1
    if (town.country && town.country !== town.name) within += (within ? ", " : "") + town.country
    return place(town.name, within, town.latitude, town.longitude, town.timezone)
  }
  return towns.map(townPlace).filter(Boolean).slice(0, MAX_RESULTS)
}

// Offline matches, then the geocoder's that aren't the same place (same name
// within about 30 km).
function merge(offline, online, limit) {
  var out = offline.slice()
  for (var i = 0; i < online.length; i++) {
    var dup = false
    for (var j = 0; j < out.length && !dup; j++) {
      dup = out[j].name.toLowerCase() === online[i].name.toLowerCase()
        && Math.abs(out[j].latitude - online[i].latitude) < 0.3
        && Math.abs(out[j].longitude - online[i].longitude) < 0.3
    }
    if (!dup) out.push(online[i])
  }
  return out.slice(0, limit || MAX_RESULTS)
}

// argv printing a zone's current UTC offset, e.g. "+0900". The zone is an
// argument, never script text, and has passed ZONE_ID.
function offsetCommand(zone) {
  if (!ZONE_ID.test(String(zone || ""))) return []
  return ["env", "TZ=" + zone, "date", "+%z"]
}

// What offsetCommand's `date` printed, in seconds east of UTC: "+0900" is
// 32400 and "-0330" is -12600. null if it printed anything else.
function parseOffset(text) {
  var printed = clean(text, 8)
  if (!/^[+-]\d{4}$/.test(printed)) return null
  var hours = Number(printed.slice(1, 3))
  var minutes = Number(printed.slice(3))
  var east = hours * 3600 + minutes * 60
  return printed.charAt(0) === "+" || east === 0 ? east : -east
}

if (typeof module !== "undefined") {
  module.exports = {
    parseCities: parseCities,
    searchCities: searchCities,
    geocodeUrl: geocodeUrl,
    parseGeocode: parseGeocode,
    merge: merge,
    offsetCommand: offsetCommand,
    parseOffset: parseOffset
  }
}
