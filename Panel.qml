import QtQuick
import Quickshell
import Quickshell.Io
import qs.Commons
import qs.Commons as Commons
import qs.Ui
import "Sun.js" as Sun
import "Astro.js" as Astro
import "Location.js" as Location
import "Places.js" as Places

// The Sun popup: today's sunrise and sunset as a wave crossing the horizon.
// Sunrise and sunset are computed on this machine (Astro.js), so the widget
// works offline. The network is only ever used to find where you are, and
// the last place found is kept for when there is none.
// Data and timers live on this root, outside the lazily built popup content,
// so the bar icon stays current while the popup is closed.
Panel {
  id: root
  moduleName: "matt.sun"
  ipcTarget: "matt.sun"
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
  readonly property string stateDir: (Quickshell.env("XDG_STATE_HOME") || Quickshell.env("HOME") + "/.local/state") + "/matt.sun"

  // Yesterday through the day after tomorrow, in the location's clock time
  // (this machine's zone). Recomputed with nowMs; it is a few dozen trig calls.
  readonly property var report: Location.hasCoordinates(location)
    ? Astro.localReport(location.latitude, location.longitude, nowMs)
    : null

  // Looking at somewhere else: { name, description, latitude, longitude,
  // zone, offsetSeconds }. null shows home. Closing the popup comes home.
  property var browsing: null
  readonly property var viewReport: browsing
    ? (browsing.offsetSeconds === null ? null
       : Astro.localReport(browsing.latitude, browsing.longitude, nowMs, browsing.offsetSeconds))
    : report
  readonly property string viewName: browsing ? browsing.name : location.name
  readonly property string viewCaption: browsing
    ? [browsing.description, Places.offsetLabel(browsing.offsetSeconds)].filter(function(s) { return s }).join(" \u00b7 ")
    : ""

  // City search.
  property bool searching: false
  property var cities: []
  property var onlineResults: []
  property string onlineQuery: ""
  property int resultIndex: 0
  property string query: ""
  readonly property var results: Places.merge(Places.searchCities(cities, query),
                                              onlineQuery === query ? onlineResults : [])

  readonly property var nextEvent: Sun.upcomingSunEvent(report, nowMs)
  // Weather Icons sunrise / sunset glyphs; a plain sun until there is a place.
  readonly property string label: nextEvent ? (nextEvent.kind === "sunrise" ? "\ue34c" : "\ue34d") : "\uf185"
  readonly property string tooltip: nextEvent
    ? (nextEvent.kind === "sunrise" ? "Sunrise " : "Sunset ") + nextEvent.clock + ", " + Sun.relativeWhen(nextEvent.at - nowMs, true)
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
  function close() {
    cancelSearch()
    browsing = null
    root.controller.hide()
  }

  function searchInput() {
    return panel.loadedContent ? panel.loadedContent.searchField : null
  }

  function startSearch() {
    query = ""
    resultIndex = 0
    searching = true
    Qt.callLater(function() {
      var field = root.searchInput()
      if (!field) return
      field.text = ""
      field.forceActiveFocus()
    })
  }

  function cancelSearch() {
    if (!searching) return
    searching = false
    searchDebounce.stop()
    Qt.callLater(function() { if (panel.loadedContent) panel.loadedContent.forceActiveFocus() })
  }

  function pick(result) {
    if (!result) return
    cancelSearch()
    browsing = {
      name: result.name, description: result.description,
      latitude: result.latitude, longitude: result.longitude,
      zone: result.zone, offsetSeconds: null
    }
    var command = Places.offsetCommand(result.zone)
    if (command.length === 0) {
      browsing = null
      return
    }
    offsetProc.command = command
    offsetProc.running = true
  }

  function goHome() { browsing = null }

  // The place being looked at becomes home for Sun and Omarchy's Weather.
  function makeHome() {
    if (!browsing) return
    homeSaveProc.command = ["omarchy-weather-location", "--set", browsing.name,
                            browsing.latitude + "," + browsing.longitude]
    homeSaveProc.running = true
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
    path: String(Qt.resolvedUrl("cities.json")).replace(/^file:\/\//, "")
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
        if (root.searching && root.query !== searchProc.pendingQuery) Qt.callLater(root.searchOnline)
      }
    }
  }

  Process {
    id: offsetProc
    stdout: StdioCollector {
      waitForEnd: true
      onStreamFinished: {
        var offset = Places.parseOffset(text)
        if (!root.browsing) return
        if (offset === null) { root.browsing = null; return }
        var b = root.browsing
        root.browsing = { name: b.name, description: b.description, latitude: b.latitude,
                          longitude: b.longitude, zone: b.zone, offsetSeconds: offset }
      }
    }
  }

  Process {
    id: homeSaveProc
    onExited: function(exitCode) {
      if (exitCode !== 0) return
      locationFile.reload()
      root.browsing = null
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
    contentWidth: panel.fittedContentWidth(Style.space(420))
    contentHeight: panel.fittedContentHeight(panel.loadedContentHeight)

    content: PanelKeyCatcher {
      property alias searchField: searchField
      implicitHeight: sunColumn.implicitHeight
      anchors.fill: parent
      blocked: root.searching
      onReturnRequested: root.startSearch()
      // Esc comes home first when looking elsewhere, then closes.
      onCloseRequested: root.browsing ? root.goHome() : root.close()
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

        // The place: click (or Return) to search for another. While looking
        // elsewhere, Home comes back and Make home keeps it.
        Item {
          anchors.left: parent.left
          anchors.right: parent.right
          anchors.leftMargin: Style.space(16)
          anchors.rightMargin: Style.space(16)
          height: Math.max(placeColumn.implicitHeight, actions.implicitHeight, searchField.implicitHeight)

          Column {
            id: placeColumn
            visible: !root.searching
            anchors.left: parent.left
            anchors.right: actions.left
            anchors.rightMargin: Style.space(8)
            anchors.verticalCenter: parent.verticalCenter
            spacing: Style.space(2)

            Text {
              width: parent.width
              textFormat: Text.PlainText
              elide: Text.ElideRight
              text: (root.viewName || "Choose a place") + "  \uf002"
              color: placeArea.containsMouse ? root.bar.foreground : Qt.darker(root.bar.foreground, 1.35)
              font.family: root.bar.fontFamily
              font.pixelSize: Style.font.bodySmall

              MouseArea {
                id: placeArea
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.PointingHandCursor
                onClicked: root.startSearch()
              }
            }
            Text {
              visible: text !== ""
              width: parent.width
              textFormat: Text.PlainText
              elide: Text.ElideRight
              text: root.viewCaption
              color: Qt.darker(root.bar.foreground, 1.6)
              font.family: root.bar.fontFamily
              font.pixelSize: Style.font.caption
            }
          }

          Row {
            id: actions
            visible: !root.searching && !!root.browsing
            anchors.right: parent.right
            anchors.verticalCenter: parent.verticalCenter
            spacing: Style.space(4)

            Button {
              text: "Home"
              iconText: "\uf015"
              foreground: root.bar.foreground
              fontFamily: root.bar.fontFamily
              fontSize: Style.font.bodySmall
              onClicked: root.goHome()
            }
            Button {
              text: "Make home"
              foreground: root.bar.foreground
              fontFamily: root.bar.fontFamily
              fontSize: Style.font.bodySmall
              onClicked: root.makeHome()
            }
          }

          TextField {
            id: searchField
            visible: root.searching
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.verticalCenter: parent.verticalCenter
            placeholderText: "Search a city"
            foreground: root.bar.foreground
            font.family: root.bar.fontFamily

            onTextChanged: {
              if (!root.searching) return
              root.query = text
              root.resultIndex = 0
              searchDebounce.restart()
            }

            Keys.onPressed: function(event) {
              if (event.key === Qt.Key_Escape) {
                root.cancelSearch()
                event.accepted = true
              } else if (event.key === Qt.Key_Down) {
                if (root.resultIndex < root.results.length - 1) root.resultIndex++
                event.accepted = true
              } else if (event.key === Qt.Key_Up) {
                if (root.resultIndex > 0) root.resultIndex--
                event.accepted = true
              } else if (event.key === Qt.Key_Return || event.key === Qt.Key_Enter) {
                root.pick(root.results[root.resultIndex])
                event.accepted = true
              }
            }
          }
        }

        Column {
          visible: root.searching && root.results.length > 0
          width: parent.width

          Repeater {
            model: root.searching ? root.results : []

            Rectangle {
              required property var modelData
              required property int index
              width: parent.width
              height: resultRow.implicitHeight + Style.space(10)
              radius: Style.cornerRadius
              color: index === root.resultIndex ? Style.hoverFillFor(root.bar.foreground, Commons.Color.accent) : "transparent"

              Row {
                id: resultRow
                anchors.left: parent.left
                anchors.leftMargin: Style.space(16)
                anchors.verticalCenter: parent.verticalCenter
                spacing: Style.space(8)

                Text {
                  textFormat: Text.PlainText
                  text: modelData.name
                  color: root.bar.foreground
                  font.family: root.bar.fontFamily
                  font.pixelSize: Style.font.body
                }
                Text {
                  anchors.verticalCenter: parent.verticalCenter
                  visible: text !== ""
                  textFormat: Text.PlainText
                  text: modelData.description || modelData.zone
                  color: Qt.darker(root.bar.foreground, 1.5)
                  font.family: root.bar.fontFamily
                  font.pixelSize: Style.font.bodySmall
                }
              }

              MouseArea {
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.PointingHandCursor
                onPositionChanged: root.resultIndex = index
                onClicked: root.pick(modelData)
              }
            }
          }
        }

        SunChart {
          width: parent.width
          report: root.viewReport
          nowMs: root.nowMs
          bar: root.bar
        }

        Text {
          anchors.horizontalCenter: parent.horizontalCenter
          textFormat: Text.PlainText
          visible: !root.viewReport && !root.searching && !root.browsing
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
