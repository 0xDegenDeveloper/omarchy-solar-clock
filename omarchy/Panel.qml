import QtQuick
import Quickshell
import Quickshell.Io
import qs.Commons
import qs.Commons as Commons
import qs.Ui
import "../engine/Sun.js" as Sun
import "../engine/Astro.js" as Astro
import "Location.js" as Location
import "../engine/Places.js" as Places
import "../engine/Moon.js" as Moon

// The Sun popup: today's sunrise and sunset as a wave crossing the horizon.
// Sunrise and sunset are computed on this machine (Astro.js), so the widget
// works offline. The network is only ever used to find where you are, and
// the last place found is kept for when there is none.
// Data and timers live on this root, outside the lazily built popup content,
// so the bar icon stays current while the popup is closed.
Panel {
  id: root
  moduleName: "io.github.0xdegendeveloper.solar-clock"
  ipcTarget: "io.github.0xdegendeveloper.solar-clock"
  manageIpc: false

  property var anchorItem: null
  // The bar tracks BarWidget.qml, not this nested panel (see omarchy.weather).
  property var hostWidget: null
  readonly property var barIdentity: hostWidget || root

  property double nowMs: Date.now()

  // Where: weather.json if it names a place (shared with Omarchy's Weather),
  // else the place geo.omarchy.org found this session, else the last one it
  // found, kept in the state file below.
  property var configuredLocation: Location.parseLocationFile("")
  property var detectedLocation: Location.parseLocationFile("")
  property var cachedLocation: Location.parseLocationFile("")
  property var geocodedLocation: Location.parseLocationFile("")
  readonly property var location: {
    var place = Location.isAutoLocation(configuredLocation)
      ? (Location.hasCoordinates(detectedLocation) ? detectedLocation : cachedLocation)
      : configuredLocation
    if (!Location.hasCoordinates(place) && place.name !== "" && geocodedLocation.name === place.name)
      return geocodedLocation
    return place
  }
  readonly property int refreshMinutes: Math.max(10, parseInt(setting("refreshMinutes", 60), 10) || 60)
  readonly property string stateDir: (Quickshell.env("XDG_STATE_HOME") || Quickshell.env("HOME") + "/.local/state") + "/omarchy-solar-clock"

  // The zone of a place picked here, { latitude, longitude, zone }, kept in
  // the state dir. weather.json has no zone, so a home set from Omarchy's
  // Weather picker, or found by geo.omarchy.org, uses this machine's zone.
  property var homeZone: null
  property var homeOffsetSeconds: null
  readonly property bool zoneMatches: !!homeZone && Location.hasCoordinates(location)
    && Math.abs(homeZone.latitude - location.latitude) < 0.0001
    && Math.abs(homeZone.longitude - location.longitude) < 0.0001
  onZoneMatchesChanged: probeOffset()
  onHomeZoneChanged: probeOffset()

  // Yesterday through the day after tomorrow, in the place's clock time.
  // Recomputed with nowMs; it is a few dozen trig calls.
  readonly property var report: Location.hasCoordinates(location)
    ? Astro.localReport(location.latitude, location.longitude, nowMs,
                        zoneMatches && homeOffsetSeconds !== null ? homeOffsetSeconds : undefined)
    : null

  // The location editor, as in Omarchy's Weather: click the place, search,
  // pick. Picking sets the place for both widgets; an empty search or the
  // clear button goes back to finding it automatically.
  property bool editingLocation: false
  property var cities: []
  property var onlineResults: []
  property string onlineQuery: ""
  property int suggestionIndex: 0
  property string query: ""
  readonly property var locationSuggestions: Places.merge(Places.searchCities(cities, query),
                                                          onlineQuery === query ? onlineResults : [])
  readonly property bool savingLocation: homeSaveProc.running

  readonly property var nextEvent: Sun.upcomingSunEvent(report, nowMs)
  // Weather Icons sunrise / sunset glyphs; a plain sun until there is a place.
  readonly property string label: nextEvent ? (nextEvent.kind === "sunrise" ? "\ue34c" : "\ue34d") : "\uf185"
  readonly property string tooltip: nextEvent
    ? Sun.tooltip(nextEvent, nowMs)
    : ""

  onLocationChanged: {
    if (!Location.hasCoordinates(location) && location.name !== "" && geocodedLocation.name !== location.name)
      geocode(location.name)
  }

  onDetectedLocationChanged: {
    if (!Location.hasCoordinates(detectedLocation)) return
    if (JSON.stringify(detectedLocation) === JSON.stringify(cachedLocation)) return
    cachedLocation = detectedLocation
    cacheMkdir.running = true
  }

  function open() {
    root.controller.show()
    locationFile.reload()
    root.nowMs = Date.now()
  }
  function openFromHotkey() { open() }
  // Two views per body, a left click switching between them; a right click
  // on the first shows its alternate. Every open, and every switch, starts
  // on the plain first view. (IDEAS/FINISHED/1-refined-view-options.md)
  //   sun  view 1: rise/set times,  "7:08 PM now · Solar noon tomorrow 11:53 AM"
  //          alt:  ago/in,          "7:08 PM now · Solar noon in 16h 45m"
  //        view 2: day and night lengths, "Day 1m 7s shorter than yesterday"
  //   moon view 1: rise/set times,  "7:08 PM now · Lunar noon tomorrow 6:13 AM"
  //          alt:  ago/in,          "7:08 PM now · Lunar noon in 11h 5m"
  //        view 2: the lunar cycle, "53% · 8 days until new moon"
  property int mode: 0
  property bool alt: false
  onModeChanged: alt = false
  function nextView() { mode = (mode + 1) % 2 }
  // Only the first view has an alternate, for now.
  function toggleAlt() { if (mode === 0) alt = !alt }

  // Which view the popup shows: "sun" or "moon". Kept as "view" on this
  // widget's bar entry in shell.json and switched by the ☀ ☾ icons on the
  // place line. A click shows the change at once (pendingView) while
  // shell.json is written and reloaded.
  property string pendingView: ""
  onSettingsChanged: pendingView = ""
  readonly property string view: {
    var v = pendingView || String(setting("view", "")).toLowerCase()
    if (v !== "sun" && v !== "moon") {
      // The earlier "views" list: its first entry.
      var old = setting("views", [])
      v = Array.isArray(old) && old.length ? String(old[0]).toLowerCase() : "sun"
    }
    return v === "moon" ? "moon" : "sun"
  }

  // One drag for every chart, in chart widths (negative is earlier), so charts
  // spanning a day and a half or a month slide alike. 0 at rest; a drag
  // moves it, letting go eases it back.
  property real shift: 0
  property real pressShift: 0
  NumberAnimation {
    id: settle
    target: root
    property: "shift"
    to: 0
    duration: Style.duration(240)
    easing.type: Easing.Bezier
    easing.bezierCurve: Style.easeOut
  }
  function scrubStart() {
    settle.stop()
    pressShift = shift
  }
  // `dx` in chart widths; the content follows the pointer, so right is earlier.
  function scrubTo(dx) {
    shift = Math.max(-Sun.SCRUB_REACH, Math.min(Sun.SCRUB_REACH, pressShift - dx))
  }
  function scrubEnd() { settle.restart() }

  // The ☀ ☾ icons are one switch: clicking the view showing switches to the
  // other, clicking the other shows it.
  function pickView(name) {
    var next = name === view ? (view === "sun" ? "moon" : "sun") : name
    pendingView = next
    viewSaveProc.command = ["omarchy", "bar", "set", root.moduleName, "view", next]
    viewSaveProc.running = true
  }

  readonly property var restingSun: Sun.daylightCurve(report, nowMs)
  readonly property double sunSpan: restingSun ? restingSun.windowEnd - restingSun.windowStart : 0
  readonly property var sunCurve: Sun.daylightCurve(report, nowMs, shift * sunSpan)
  readonly property int offset: report ? report.utc_offset_seconds : 0

  // The moon's rises and sets share the sun chart's window. They are found
  // once an hour over the scrub's reach; the wave follows drags.
  readonly property double hourMs: Math.floor(nowMs / 3600000) * 3600000
  readonly property var moonEvents: Location.hasCoordinates(location)
    ? Moon.moonEvents(location.latitude, location.longitude, hourMs - Moon.EVENT_PAD_MS, hourMs + Moon.EVENT_PAD_MS)
    : []
  readonly property var moonCurve: {
    if (!sunCurve || !report) return null
    var zone = offset
    var now = nowMs
    return Moon.moonCurve(location.latitude, location.longitude, moonEvents,
                          sunCurve.windowStart, sunCurve.windowEnd, now,
                          function(ms) { return Sun.clockFromMs(ms, zone) },
                          function(ms) { return Sun.relativeWhen(ms - now, ms > now) })
  }

  // The lunar cycle: new and full moons over the scrub's reach, found once
  // an hour; the wave follows drags.
  readonly property var principalPhases: Moon.principalPhases(hourMs - Moon.PHASE_PAD_MS, hourMs + Moon.PHASE_PAD_MS)
  readonly property var cycleCurve: {
    var zone = offset
    var months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
    return Moon.cycleCurve(nowMs, shift * Moon.SYNODIC_MS, principalPhases, function(ms) {
      var d = new Date(ms + zone * 1000)
      return months[d.getUTCMonth()] + " " + d.getUTCDate()
    })
  }

  readonly property var noon: Location.hasCoordinates(location) && report
    ? Astro.nextNoon(location.latitude, location.longitude, nowMs, offset)
    : null
  readonly property var lunarNoon: Location.hasCoordinates(location)
    ? Moon.nextTransit(Math.floor(nowMs / 60000) * 60000, location.latitude, location.longitude)
    : null

  readonly property string sunLine: {
    if (!report) return ""
    if (mode === 1) return Sun.changeLine(noon)
    return Sun.nowLine("Solar", noon ? noon.noonMs : null, nowMs, offset, alt)
  }

  readonly property string moonLine: mode === 1
    ? Moon.cycleLine(Moon.phase(nowMs).illumination, principalPhases, nowMs)
    : Sun.nowLine("Lunar", lunarNoon, nowMs, offset, alt)

  function close() {
    cancelEditingLocation()
    mode = 0
    alt = false
    settle.stop()
    shift = 0
    root.controller.hide()
  }

  function locationInput() {
    return panel.loadedContent ? panel.loadedContent.locationField : null
  }

  function startEditingLocation() {
    query = ""
    suggestionIndex = 0
    editingLocation = true
    Qt.callLater(function() {
      var field = root.locationInput()
      if (!field) return
      field.text = root.configuredLocation.name
      field.selectAll()
      field.forceActiveFocus()
    })
  }

  function cancelEditingLocation() {
    if (!editingLocation) return
    editingLocation = false
    searchDebounce.stop()
    Qt.callLater(function() { if (panel.loadedContent) panel.loadedContent.forceActiveFocus() })
  }

  // Return in the field: an empty search clears, else the highlighted
  // suggestion is picked.
  function commitLocation() {
    var field = root.locationInput()
    var text = field ? field.text.replace(/^\s+|\s+$/g, "") : ""
    if (text === "") clearLocation()
    else pickSuggestion(locationSuggestions[suggestionIndex])
  }

  function pickSuggestion(suggestion) {
    if (!suggestion || savingLocation) return
    if (suggestion.zone) {
      homeZone = { latitude: suggestion.latitude, longitude: suggestion.longitude, zone: suggestion.zone }
      zoneFile.setText(JSON.stringify(homeZone) + "\n")
    }
    homeSaveProc.command = ["omarchy-weather-location", "--set", suggestion.name,
                            suggestion.latitude + "," + suggestion.longitude]
    homeSaveProc.running = true
  }

  function clearLocation() {
    if (savingLocation) return
    homeSaveProc.command = ["omarchy-weather-location", "--clear"]
    homeSaveProc.running = true
  }

  function probeOffset() {
    if (!zoneMatches) { homeOffsetSeconds = null; return }
    var command = Places.offsetCommand(homeZone.zone)
    if (command.length === 0 || offsetProc.running) return
    offsetProc.command = command
    offsetProc.running = true
  }

  function searchOnline() {
    var url = Places.geocodeUrl(query)
    if (url === "" || searchProc.running) return
    searchProc.pendingQuery = query
    searchProc.command = ["curl", "-fsS", "--max-time", "5", "--max-filesize", "65536", url]
    searchProc.running = true
  }

  function toggle() { root.opened ? close() : open() }

  function switchPanel(direction) {
    if (root.bar && typeof root.bar.switchPanelFrom === "function")
      return root.bar.switchPanelFrom(root.barIdentity, direction)
    return false
  }

  // Middle-click: look up where this machine is again.
  function refresh() {
    locationFile.reload()
    if (Location.isAutoLocation(configuredLocation)) detectLocation()
    root.nowMs = Date.now()
  }

  function geocode(name) {
    var url = Location.geocodeUrl(name)
    if (url === "" || geocodeProc.running) return
    geocodeProc.pendingName = name
    geocodeProc.command = ["curl", "-fsS", "--max-time", "5", "--max-filesize", "65536", url]
    geocodeProc.running = true
  }

  function detectLocation() {
    if (!locationProc.running) locationProc.running = true
  }

  property FileView locationFile: FileView {
    path: Quickshell.env("HOME") + "/.local/state/omarchy/settings/weather.json"
    watchChanges: true
    printErrors: false
    onFileChanged: reload()
    onLoaded: root.configuredLocation = Location.parseLocationFile(text())
    onLoadFailed: root.configuredLocation = Location.parseLocationFile("")
  }

  // The last place geo.omarchy.org found, for starting up offline.
  property FileView cacheFile: FileView {
    path: root.stateDir + "/location.json"
    watchChanges: false
    atomicWrites: true
    printErrors: false
    onLoaded: root.cachedLocation = Location.parseLocationFile(text())
  }

  Process {
    id: cacheMkdir
    command: ["mkdir", "-p", root.stateDir]
    onExited: function(exitCode) {
      if (exitCode === 0) cacheFile.setText(JSON.stringify(root.cachedLocation) + "\n")
    }
  }

  Process {
    id: geocodeProc
    property string pendingName: ""
    stdout: StdioCollector {
      waitForEnd: true
      onStreamFinished: {
        var raw = String(text || "")
        if (raw.length > 65536) return
        root.geocodedLocation = Location.parseGeocode(raw, geocodeProc.pendingName)
      }
    }
  }

  // Omarchy's own lookup, used while weather.json names no place. Offline it
  // fails quietly and the cached place stands.
  Process {
    id: locationProc
    command: ["curl", "-fsS", "--max-time", "4", "--max-filesize", "16384", "https://geo.omarchy.org/"]
    stdout: StdioCollector {
      waitForEnd: true
      onStreamFinished: {
        var detected = Location.parseLocationFile(text)
        if (Location.hasCoordinates(detected)) root.detectedLocation = detected
      }
    }
  }

  property FileView citiesFile: FileView {
    path: String(Qt.resolvedUrl("../engine/cities.json")).replace(/^file:\/\//, "")
    printErrors: false
    onLoaded: root.cities = Places.parseCities(text())
  }

  Timer {
    id: searchDebounce
    interval: 350
    onTriggered: root.searchOnline()
  }

  // Online, the geocoder adds towns the offline list lacks. Offline it fails
  // quietly and the offline matches stand.
  Process {
    id: searchProc
    property string pendingQuery: ""
    stdout: StdioCollector {
      waitForEnd: true
      onStreamFinished: {
        var raw = String(text || "")
        if (raw.length > 65536) return
        root.onlineResults = Places.parseGeocode(raw)
        root.onlineQuery = searchProc.pendingQuery
        if (root.editingLocation && root.query !== searchProc.pendingQuery) Qt.callLater(root.searchOnline)
      }
    }
  }

  Process {
    id: offsetProc
    stdout: StdioCollector {
      waitForEnd: true
      onStreamFinished: root.homeOffsetSeconds = Places.parseOffset(text)
    }
  }

  property FileView zoneFile: FileView {
    path: root.stateDir + "/zone.json"
    watchChanges: false
    atomicWrites: true
    printErrors: false
    onLoaded: {
      try {
        var z = JSON.parse(text())
        var lat = parseFloat(z.latitude), lon = parseFloat(z.longitude)
        root.homeZone = isFinite(lat) && isFinite(lon) && Places.offsetCommand(z.zone).length
          ? { latitude: lat, longitude: lon, zone: String(z.zone) } : null
      } catch (e) {
        root.homeZone = null
      }
    }
  }

  // Before anything is written there.
  Process {
    running: true
    command: ["mkdir", "-p", root.stateDir]
  }

  Process {
    id: viewSaveProc
  }

  Process {
    id: homeSaveProc
    onExited: function(exitCode) {
      locationFile.reload()
      if (exitCode === 0) root.cancelEditingLocation()
    }
  }

  // The first read can race shell startup; one delayed reload settles it.
  Timer {
    interval: 1500
    running: true
    onTriggered: locationFile.reload()
  }

  Timer {
    interval: root.refreshMinutes * 60 * 1000
    running: true
    repeat: true
    triggeredOnStart: true
    onTriggered: {
      if (Location.isAutoLocation(root.configuredLocation)) root.detectLocation()
      root.probeOffset()
    }
  }

  // Often enough that the icon and labels flip at sunrise and sunset.
  Timer {
    interval: 30000
    running: true
    repeat: true
    triggeredOnStart: true
    onTriggered: root.nowMs = Date.now()
  }

  ShellIpc {
    target: root.ipcTarget

    function open(): void { root.open() }
    function close(): void { root.close() }
    function show(): void { root.open() }
    function hide(): void { root.close() }
    function toggle(): void { root.toggle() }
  }

  KeyboardPanel {
    id: panel
    anchorItem: root.anchorItem
    owner: root.barIdentity
    bar: root.bar
    open: root.opened
    centerOnBar: false
    focusTarget: panel.loadedContent
    // Omarchy's Weather popup's width, so the two line up.
    contentWidth: panel.fittedContentWidth(Style.space(480))
    contentHeight: panel.fittedContentHeight(panel.loadedContentHeight)

    // WORKAROUND for omacom/omarchy#16648 (third-party popups need two
    // clicks to switch to another bar icon). Cut the bar strip out of the
    // popup's click-catching overlay so a bar click goes straight to the bar.
    // Costs: a click on empty bar space no longer closes the popup, and it
    // reads KeyboardPanel's private _barStripSize. Delete this whole mask
    // once #16648 is fixed (see README, "Workarounds").
    mask: Region {
      width: panel.screenW
      height: panel.screenH
      Region {
        intersection: Intersection.Subtract
        x: panel.barPos === "right" ? panel.screenW - panel._barStripSize : 0
        y: panel.barPos === "bottom" ? panel.screenH - panel._barStripSize : 0
        width: panel.barPos === "left" || panel.barPos === "right" ? panel._barStripSize : panel.screenW
        height: panel.barPos === "left" || panel.barPos === "right" ? panel.screenH : panel._barStripSize
      }
    }

    content: PanelKeyCatcher {
      property alias locationField: locationField
      implicitHeight: sunColumn.implicitHeight
      anchors.fill: parent
      blocked: root.editingLocation
      onReturnRequested: root.startEditingLocation()
      onCloseRequested: root.close()
      onTabRequested: function(direction) { root.switchPanel(direction) }
      // Nothing to move between inside the popup, so ←/→ (h/l) step to the
      // neighbouring bar popup too.
      onMoveRequested: function(dx, dy) { if (dx !== 0) root.switchPanel(dx) }

      Column {
        id: sunColumn
        width: parent.width
        topPadding: Style.space(14)
        bottomPadding: Style.space(14)
        spacing: Style.space(10)

        // The header line: the place on the left, the view toggles on the right.
        Item {
          width: parent.width
          height: Math.max(placeRow.implicitHeight, editRow.implicitHeight, Style.space(22))

          // The place, as Omarchy's Weather shows it: pin and name; click (or
          // Return) to search for another.
          Row {
            id: placeRow
            anchors.left: parent.left
            anchors.leftMargin: Style.space(16)
            anchors.verticalCenter: parent.verticalCenter
            visible: !root.editingLocation
            spacing: Style.space(6)

            TapHandler {
              onTapped: root.startEditingLocation()
            }
            HoverHandler {
              cursorShape: Qt.PointingHandCursor
            }

            Text {
              text: "\uf041"  // nf-fa-map_marker
              color: Qt.darker(root.bar.foreground, 1.4)
              font.family: root.bar.fontFamily
              font.pixelSize: Style.font.body
              anchors.verticalCenter: parent.verticalCenter
            }
            Text {
              textFormat: Text.PlainText
              text: (root.location.name || "Set location").toUpperCase()
              color: Qt.darker(root.bar.foreground, 1.4)
              font.family: root.bar.fontFamily
              font.pixelSize: Style.font.body
              font.letterSpacing: 1
              anchors.verticalCenter: parent.verticalCenter
            }
          }

          Row {
            id: editRow
            anchors.left: parent.left
            anchors.leftMargin: Style.space(16)
            anchors.verticalCenter: parent.verticalCenter
            visible: root.editingLocation
            spacing: Style.space(6)

            TextField {
              id: locationField
              width: Style.space(190)
              enabled: !root.savingLocation
              placeholderText: Commons.I18n.t("weather.searchCity")
              foreground: root.bar.foreground
              font.family: root.bar.fontFamily

              onTextChanged: {
                if (!root.editingLocation || root.savingLocation) return
                root.query = text
                root.suggestionIndex = 0
                searchDebounce.restart()
              }

              Keys.onPressed: function(event) {
                if (event.key === Qt.Key_Escape) {
                  root.cancelEditingLocation()
                  event.accepted = true
                } else if (event.key === Qt.Key_Down) {
                  if (root.suggestionIndex < root.locationSuggestions.length - 1) root.suggestionIndex++
                  event.accepted = true
                } else if (event.key === Qt.Key_Up) {
                  if (root.suggestionIndex > 0) root.suggestionIndex--
                  event.accepted = true
                } else if (event.key === Qt.Key_Return || event.key === Qt.Key_Enter) {
                  root.commitLocation()
                  event.accepted = true
                }
              }
            }

            // Clear back to finding the place automatically; a spinner while
            // a pick is being saved.
            Rectangle {
              width: Style.space(18)
              height: Style.space(18)
              anchors.verticalCenter: parent.verticalCenter
              radius: Math.min(4, Style.cornerRadius)
              color: !root.savingLocation && clearLocationArea.containsMouse ? Style.hoverFillFor(root.bar.foreground, Commons.Color.accent) : "transparent"

              Text {
                textFormat: Text.PlainText
                anchors.centerIn: parent
                text: root.savingLocation ? "󰦖" : "\u2715"
                font.family: root.bar.fontFamily
                color: Qt.darker(root.bar.foreground, 1.4)
                font.pixelSize: Style.font.bodySmall

                RotationAnimator on rotation {
                  running: root.savingLocation && !Style.reduceMotion
                  from: 0; to: 360
                  duration: Style.duration(800)
                  loops: Animation.Infinite
                }
              }

              MouseArea {
                id: clearLocationArea
                anchors.fill: parent
                enabled: !root.savingLocation
                hoverEnabled: true
                cursorShape: enabled ? Qt.PointingHandCursor : Qt.ArrowCursor
                onClicked: root.clearLocation()
              }
            }
          }

          // Which view shows: sun or moon, right of the place so the icons
          // stay put as the panel grows or shrinks. The one showing is lit.
          Row {
            visible: !!root.report
            anchors.right: parent.right
            anchors.rightMargin: Style.space(12)
            anchors.verticalCenter: parent.verticalCenter
            spacing: Style.space(2)

            Repeater {
              model: [{ name: "sun", glyph: "\uf185", label: "Sun" }, { name: "moon", glyph: "\uf186", label: "Moon" }]

              Rectangle {
                required property var modelData
                readonly property bool on: root.view === modelData.name
                width: Style.space(22)
                height: Style.space(22)
                radius: Math.min(4, Style.cornerRadius)
                color: toggleArea.containsMouse ? Style.hoverFillFor(root.bar.foreground, Commons.Color.accent) : "transparent"

                Text {
                  anchors.centerIn: parent
                  textFormat: Text.PlainText
                  text: modelData.glyph
                  color: root.bar.foreground
                  opacity: parent.on ? 0.9 : 0.3
                  font.family: root.bar.fontFamily
                  font.pixelSize: Style.font.body
                }

                MouseArea {
                  id: toggleArea
                  anchors.fill: parent
                  hoverEnabled: true
                  cursorShape: Qt.PointingHandCursor
                  onClicked: root.pickView(modelData.name)
                }
              }
            }
          }
        }

        // Suggestions while the place is being edited.
        Column {
          visible: root.editingLocation && !root.savingLocation && root.locationSuggestions.length > 0
          width: parent.width
          spacing: 0

          Repeater {
            model: root.editingLocation ? root.locationSuggestions : []

            Rectangle {
              required property var modelData
              required property int index
              width: parent.width
              height: suggestionRow.implicitHeight + Style.space(12)
              radius: Style.cornerRadius
              color: index === root.suggestionIndex ? Style.hoverFillFor(root.bar.foreground, Commons.Color.accent) : "transparent"

              Row {
                id: suggestionRow
                anchors.left: parent.left
                anchors.leftMargin: Style.space(16)
                anchors.verticalCenter: parent.verticalCenter
                spacing: Style.space(8)

                Text {
                  textFormat: Text.PlainText
                  text: modelData.name
                  color: index === root.suggestionIndex ? Style.hoverStateColor(root.bar.foreground, Commons.Color.accent) : root.bar.foreground
                  font.family: root.bar.fontFamily
                  font.pixelSize: Style.font.body
                }
                Text {
                  textFormat: Text.PlainText
                  visible: text !== ""
                  text: modelData.description || modelData.zone
                  color: Qt.darker(root.bar.foreground, 1.5)
                  font.family: root.bar.fontFamily
                  font.pixelSize: Style.font.bodySmall
                  anchors.verticalCenter: parent.verticalCenter
                }
              }

              MouseArea {
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.PointingHandCursor
                onPositionChanged: root.suggestionIndex = index
                onClicked: root.pickSuggestion(modelData)
              }
            }
          }
        }

        // The view: its wave, then a line about it underneath.
        Column {
          id: viewBlock
          readonly property bool moon: root.view === "moon"
          width: parent.width
          spacing: Style.space(6)
          readonly property var curve: moon ? (root.mode === 1 ? root.cycleCurve : root.moonCurve) : root.sunCurve
          visible: !!root.report && !!curve

          HorizonChart {
            width: parent.width
            curve: viewBlock.curve
            heightAt: viewBlock.moon ? Moon.sampledHeight : Sun.solarHeight
            labelMode: root.mode === 1 ? (viewBlock.moon ? "clock" : "sections") : (root.alt ? "when" : "clock")
            sections: !viewBlock.moon && root.mode === 1 ? Sun.sections(root.sunCurve) : []
            bar: root.bar
            onToggled: root.nextView()
            onAltToggled: root.toggleAlt()
            onScrubStarted: root.scrubStart()
            onScrubbed: function(dx) { root.scrubTo(dx) }
            onScrubEnded: root.scrubEnd()
          }

          Text {
            visible: text !== ""
            anchors.left: parent.left
            anchors.leftMargin: Style.space(16)
            textFormat: Text.PlainText
            text: viewBlock.moon ? root.moonLine : root.sunLine
            color: Qt.darker(root.bar.foreground, 1.35)
            font.family: root.bar.fontFamily
            font.pixelSize: Style.font.bodySmall
          }
        }

        Text {
          anchors.horizontalCenter: parent.horizontalCenter
          textFormat: Text.PlainText
          visible: !root.report && !root.editingLocation
          text: "No location yet: set one in the Weather popup, or connect once so it can be found"
          wrapMode: Text.Wrap
          width: parent.width - Style.space(32)
          horizontalAlignment: Text.AlignHCenter
          color: Qt.darker(root.bar.foreground, 1.35)
          font.family: root.bar.fontFamily
          font.pixelSize: Style.font.bodySmall
        }
      }
    }
  }
}
