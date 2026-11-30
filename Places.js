// Finding another place to look at the sun from. Offline first: cities.json is
// omarchy.elsewhen's catalogue (MIT, see LICENSE) of [name, IANA zone, lat,
// lon, rank]. Online, Open-Meteo's geocoder adds every other town, with its
// zone. A zone's UTC offset comes from `date` (tzdata on this machine), so a
// picked place's clock times need no network either.

var ZONE_ID = /^[A-Za-z0-9_+\-\/]+$/
var MAX_RESULTS = 6

function clean(text, max) {
  return String(text || "").replace(/^\s+|\s+$/g, "").slice(0, max || 120)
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
  var rows
  try { rows = JSON.parse(String(raw || "[]")) } catch (e) { return [] }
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
// containing it, bigger cities first within each.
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
  return starts.sort(byRank).concat(contains.sort(byRank)).slice(0, limit || MAX_RESULTS)
}

function geocodeUrl(query) {
  var q = clean(query, 200)
  if (q.length < 2) return ""
  return "https://geocoding-api.open-meteo.com/v1/search?name=" + encodeURIComponent(q)
    + "&count=" + MAX_RESULTS + "&language=en&format=json"
}

function parseGeocode(raw) {
  var data
  try { data = JSON.parse(String(raw || "{}")) } catch (e) { return [] }
  var results = data && Array.isArray(data.results) ? data.results : []
  var out = []
  for (var i = 0; i < results.length && out.length < MAX_RESULTS; i++) {
    var r = results[i] || {}
    var where = [r.admin1, r.country].filter(function(s) { return s && s !== r.name }).join(", ")
    var p = place(r.name, where, r.latitude, r.longitude, r.timezone)
    if (p) out.push(p)
  }
  return out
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

// "+0900" -> 32400, "-0330" -> -12600, else null.
function parseOffset(text) {
  var m = /^([+-])(\d{2})(\d{2})$/.exec(clean(text, 8))
  if (!m) return null
  var seconds = (parseInt(m[2], 10) * 60 + parseInt(m[3], 10)) * 60
  return m[1] === "-" ? -seconds : seconds
}

// "UTC+9", "UTC−3:30", "UTC" for the popup's caption.
function offsetLabel(seconds) {
  if (seconds === null || seconds === undefined || !isFinite(seconds)) return ""
  if (seconds === 0) return "UTC"
  var minutes = Math.abs(Math.round(seconds / 60))
  var h = Math.floor(minutes / 60)
  var m = minutes % 60
  return "UTC" + (seconds < 0 ? "−" : "+") + h + (m ? ":" + (m < 10 ? "0" : "") + m : "")
}

if (typeof module !== "undefined") {
  module.exports = {
    parseCities: parseCities,
    searchCities: searchCities,
    geocodeUrl: geocodeUrl,
    parseGeocode: parseGeocode,
    merge: merge,
    offsetCommand: offsetCommand,
    parseOffset: parseOffset,
    offsetLabel: offsetLabel
  }
}
