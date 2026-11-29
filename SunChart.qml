import QtQuick
import qs.Commons
import "Sun.js" as Sun

// Day and night under the forecast: a divider, the sunrise and sunset labels,
// and a wave that crosses the horizon at each of them. Panel.qml places one of
// these after the forecast row and hands it the Open-Meteo daily report.
Column {
  id: chart

  // Open-Meteo daily forecast response, with sunrise/sunset and past_days=1.
  property var report: null
  // The bar, for its foreground color and font.
  property var bar: null
  // Draw the divider above the chart (the forecast row is showing).
  property bool showDivider: true

  // Re-checked often enough that the popup flips at sunrise and sunset
  // without waiting for the forecast refresh.
  property double nowMs: Date.now()

  // The curve crosses the horizon at the sunrise and sunset labels.
  readonly property var daylight: Sun.daylightCurve(report, nowMs)

  visible: !!daylight

  Timer {
    interval: 30000
    repeat: true
    running: true
    triggeredOnStart: true
    onTriggered: chart.nowMs = Date.now()
  }

  Rectangle {
    visible: chart.showDivider
    width: parent.width
    height: Style.spacing.hairline
    color: chart.bar.foreground
    opacity: 0.12
  }

  Column {
    width: parent.width
    spacing: Style.space(8)

    Item {
      id: dayLabels
      anchors.left: parent.left
      anchors.right: parent.right
      anchors.leftMargin: Style.space(16)
      anchors.rightMargin: Style.space(16)
      height: Math.max(mark0.implicitHeight, mark1.implicitHeight, mark2.implicitHeight)

      // Center the stack on its crossing. A label that would leave the
      // card stops at the edge, and a later one shifts right if the two
      // would overlap.
      function eventX(fraction, labelWidth, earlierRight) {
        var span = width
        var x = fraction * span - labelWidth / 2
        if (earlierRight !== undefined) x = Math.max(x, earlierRight + Style.space(8))
        return Math.max(0, Math.min(x, Math.max(0, span - labelWidth)))
      }

      function markerAt(index) {
        var curve = chart.daylight
        if (!curve || !curve.markers || index < 0 || index >= curve.markers.length) return null
        return curve.markers[index]
      }

      component SunMark: Column {
        id: mark
        property int markerIndex: -1
        readonly property var event: dayLabels.markerAt(markerIndex)
        visible: !!event
        spacing: Style.space(2)
        opacity: event && event.role === "context" ? 0.62 : 1
        width: Math.max(iconText.implicitWidth, clockText.implicitWidth, whenText.implicitWidth,
                        relationText.visible ? relationText.implicitWidth : 0)

        Text {
          id: iconText
          anchors.horizontalCenter: parent.horizontalCenter
          textFormat: Text.PlainText
          text: mark.event ? (mark.event.kind === "sunset" ? "\ue34d" : "\ue34c") : ""
          color: chart.bar.foreground
          font.family: chart.bar.fontFamily
          font.pixelSize: Style.font.display
        }
        Text {
          id: clockText
          anchors.horizontalCenter: parent.horizontalCenter
          textFormat: Text.PlainText
          text: mark.event ? mark.event.clock : ""
          color: chart.bar.foreground
          font.family: chart.bar.fontFamily
          font.pixelSize: Style.font.title
        }
        Text {
          id: whenText
          anchors.horizontalCenter: parent.horizontalCenter
          textFormat: Text.PlainText
          text: mark.event ? mark.event.when : ""
          color: Qt.darker(chart.bar.foreground, 1.5)
          font.family: chart.bar.fontFamily
          font.pixelSize: Style.font.bodySmall
        }
        Text {
          id: relationText
          anchors.horizontalCenter: parent.horizontalCenter
          textFormat: Text.PlainText
          visible: mark.event && mark.event.relation !== ""
          text: mark.event ? mark.event.relation : ""
          color: Qt.darker(chart.bar.foreground, 1.5)
          font.family: chart.bar.fontFamily
          font.pixelSize: Style.font.bodySmall
        }
      }

      SunMark {
        id: mark0
        markerIndex: 0
        x: dayLabels.eventX(event ? event.fraction : 0, width)
      }
      SunMark {
        id: mark1
        markerIndex: 1
        x: dayLabels.eventX(event ? event.fraction : 0, width, mark0.x + mark0.width)
      }
      SunMark {
        id: mark2
        markerIndex: 2
        x: dayLabels.eventX(event ? event.fraction : 0, width, mark1.x + mark1.width)
      }
    }

    Canvas {
      id: dayCanvas
      anchors.left: parent.left
      anchors.right: parent.right
      anchors.leftMargin: Style.space(16)
      anchors.rightMargin: Style.space(16)
      height: Style.space(96)
      renderStrategy: Canvas.Cooperative

      property color ink: chart.bar ? chart.bar.foreground : "#ffffff"

      onInkChanged: requestPaint()
      onWidthChanged: requestPaint()
      onHeightChanged: requestPaint()
      onVisibleChanged: requestPaint()

      Connections {
        target: chart
        function onDaylightChanged() { dayCanvas.requestPaint() }
      }

      onPaint: {
        var ctx = getContext("2d")
        ctx.reset()
        var curve = chart.daylight
        if (!curve || width <= 0 || height <= 0) return

        var pad = Style.space(6)
        var mid = height / 2
        var amp = Math.max(1, mid - pad)
        var steps = 96
        function xAt(fraction) { return fraction * width }
        function heightAt(fraction) { return Sun.solarHeight(curve, fraction) }
        function yAt(fraction) { return mid - heightAt(fraction) * amp }

        var pts = []
        var s
        for (s = 0; s <= steps; s++) {
          var fraction = s / steps
          pts.push({ x: xAt(fraction), y: yAt(fraction), h: heightAt(fraction) })
        }

        function fillLobe(above) {
          ctx.beginPath()
          var drawing = false
          for (var i = 0; i < pts.length; i++) {
            var inside = above ? pts[i].h >= 0 : pts[i].h <= 0
            if (inside) {
              if (!drawing) {
                ctx.moveTo(pts[i].x, mid)
                drawing = true
              }
              ctx.lineTo(pts[i].x, pts[i].y)
            } else if (drawing) {
              ctx.lineTo(pts[i].x, mid)
              drawing = false
            }
          }
          if (drawing) ctx.lineTo(pts[pts.length - 1].x, mid)
          ctx.fillStyle = Util.alpha(ink, above ? 0.16 : 0.10)
          ctx.fill()
        }
        fillLobe(true)
        fillLobe(false)

        ctx.beginPath()
        ctx.setLineDash([Style.space(1.5), Style.space(4)])
        ctx.moveTo(0, mid)
        ctx.lineTo(width, mid)
        ctx.strokeStyle = Util.alpha(ink, 0.45)
        ctx.lineWidth = 1
        ctx.stroke()
        ctx.setLineDash([])

        ctx.beginPath()
        ctx.moveTo(pts[0].x, pts[0].y)
        for (s = 1; s < pts.length; s++) ctx.lineTo(pts[s].x, pts[s].y)
        ctx.strokeStyle = Util.alpha(ink, 0.9)
        ctx.lineWidth = 2
        ctx.lineJoin = "round"
        ctx.lineCap = "round"
        ctx.stroke()

        var nowX = xAt(curve.nowFraction)
        var nowY = yAt(curve.nowFraction)
        ctx.beginPath()
        ctx.arc(nowX, nowY, Style.space(4), 0, Math.PI * 2)
        ctx.fillStyle = ink
        ctx.fill()
      }
    }

    Text {
      anchors.horizontalCenter: parent.horizontalCenter
      textFormat: Text.PlainText
      text: chart.daylight ? chart.daylight.phase : ""
      color: Qt.darker(chart.bar.foreground, 1.35)
      font.family: chart.bar.fontFamily
      font.pixelSize: Style.font.bodySmall
    }
  }
}
