// Where to compute the sun for. The Sun widget shares Omarchy's weather
// location (~/.local/state/omarchy/settings/weather.json, written by
// omarchy-weather-location), so setting a place in the stock Weather popup
// moves the sun too. With nothing set, geo.omarchy.org answers in the same
// {"name", "latitude", "longitude"} shape. Adapted from omarchy.weather's
// Model.js (MIT, see LICENSE).

var UNSET = { name: "", latitude: null, longitude: null }

function parseLocationFile(raw) {
  try {
    var data = JSON.parse(String(raw || ""))
    if (!data || typeof data !== "object") return UNSET
    var latitude = parseFloat(data.latitude)
    var longitude = parseFloat(data.longitude)
    var hasCoordinates = isFinite(latitude) && isFinite(longitude)
      && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180
    var name = typeof data.name === "string" ? data.name.replace(/^\s+|\s+$/g, "").slice(0, 200) : ""
    return {
      name: name,
      latitude: hasCoordinates ? latitude : null,
      longitude: hasCoordinates ? longitude : null
    }
  } catch (e) {
    return UNSET
  }
}

function isAutoLocation(state) {
  var s = state || {}
  return String(s.name || "") === "" && (s.latitude === null || s.latitude === undefined)
}

function hasCoordinates(state) {
  return !!state && state.latitude !== null && state.latitude !== undefined
    && state.longitude !== null && state.longitude !== undefined
}

// The stored place, or with none stored, the detected one.
function effectiveLocation(configured, detected) {
  return isAutoLocation(configured) && detected ? detected : configured
}

// A weather.json holding only a name (hand-edited) is looked up once through
// Open-Meteo's geocoder.
function geocodeUrl(name) {
  var query = String(name || "").replace(/^\s+|\s+$/g, "")
  if (query === "") return ""
  return "https://geocoding-api.open-meteo.com/v1/search?name=" + encodeURIComponent(query.slice(0, 200))
    + "&count=1&language=en&format=json"
}

function parseGeocode(raw, name) {
  try {
    var data = JSON.parse(String(raw || "{}"))
    var hit = data && data.results && data.results[0]
    if (!hit) return UNSET
    return parseLocationFile(JSON.stringify({ name: name, latitude: hit.latitude, longitude: hit.longitude }))
  } catch (e) {
    return UNSET
  }
}

if (typeof module !== "undefined") {
  module.exports = {
    parseLocationFile: parseLocationFile,
    isAutoLocation: isAutoLocation,
    hasCoordinates: hasCoordinates,
    effectiveLocation: effectiveLocation,
    geocodeUrl: geocodeUrl,
    parseGeocode: parseGeocode
  }
}
