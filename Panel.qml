import QtQuick
import Quickshell
import Quickshell.Io
import qs.Commons
import qs.Ui
import "Sun.js" as Sun
import "Astro.js" as Astro
import "Location.js" as Location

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
  function close() { root.controller.hide() }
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
      implicitHeight: sunColumn.implicitHeight
      anchors.fill: parent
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

        Text {
          anchors.left: parent.left
          anchors.leftMargin: Style.space(16)
          textFormat: Text.PlainText
          visible: text !== ""
          text: root.location.name
          color: Qt.darker(root.bar.foreground, 1.35)
          font.family: root.bar.fontFamily
          font.pixelSize: Style.font.bodySmall
        }

        SunChart {
          width: parent.width
          report: root.report
          nowMs: root.nowMs
          bar: root.bar
        }

        Text {
          anchors.horizontalCenter: parent.horizontalCenter
          textFormat: Text.PlainText
          visible: !root.report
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
