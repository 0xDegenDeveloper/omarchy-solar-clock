import QtQuick
import qs.Commons
import "Sun.js" as Sun

// Day and night as a wave crossing a dotted horizon at each sunrise and
// sunset. Each crossing's label sits above the horizon on the side the wave
// leaves empty: left of a sunrise, right of a sunset. A click flips the
// labels between clock times and "in 2h 5m" / "3h 10m ago"; a drag slides
// the timeline and eases back on release.
Column {
  id: chart

  // Daily sunrise/sunset report from Astro.localReport (yesterday onward).
  property var report: null
  property double nowMs: Date.now()
  // The bar, for its foreground color and font.
  property var bar: null
  // Label each crossing with how long ago or until, instead of its clock time.
  property bool relative: false

  // A click (no drag) anywhere on the chart.
  signal toggled()

  NumberAnimation {
    id: settle
    target: chart
    property: "shiftMs"
    to: 0
    duration: Style.duration(240)
    easing.type: Easing.Bezier
    easing.bezierCurve: Style.easeOut
  }

  // How far the timeline is dragged, in ms (negative is earlier). 0 at rest;
  // a drag moves it, letting go eases it back.
  property real shiftMs: 0
  readonly property var restingDaylight: Sun.daylightCurve(report, nowMs)
  readonly property var daylight: Sun.daylightCurve(report, nowMs, shiftMs)
  readonly property color ink: bar ? bar.foreground : "#ffffff"
  readonly property string fontFamily: bar ? bar.fontFamily : Style.font.family

  visible: !!restingDaylight
  spacing: Style.space(6)

  FontMetrics {
    id: clockMetrics
    font.family: chart.fontFamily
    font.pixelSize: Style.font.bodySmall
  }

  Item {
    id: plot
    anchors.left: parent.left
    anchors.right: parent.right
    // A little inset from the card's sides: enough to keep the wave off the
    // edge, not a full text margin.
    anchors.leftMargin: Style.space(6)
    anchors.rightMargin: Style.space(6)
    height: Style.space(104)

    // Text boxes for every crossing, in plot coordinates. A label sits in the
    // empty corner above the horizon beside its crossing (left of a sunrise,
    // right of a sunset). When it would run off the card there, as a long
    // "15h 5m ago" does near the edge, it takes the other empty corner below
    // the horizon instead, rather than sliding over the wave. Two that still
    // overlap stack away from the horizon.
    readonly property var labels: {
      var curve = chart.daylight
      if (!curve || !curve.markers || width <= 0) return []
      var mid = height / 2
      var gapX = Style.space(5)
      var gapY = Style.space(3)
      var h = clockMetrics.height
      var out = []
      function clampX(x, w) { return Math.max(0, Math.min(x, width - w)) }

      for (var i = 0; i < curve.markers.length; i++) {
        var m = curve.markers[i]
        var x = m.fraction * width
        var rise = m.kind === "sunrise"
        var label = chart.relative ? m.when : m.clock
        var w = clockMetrics.advanceWidth(label)

        var aboveX = rise ? x - gapX - w : x + gapX
        var fitsAbove = aboveX >= 0 && aboveX + w <= width
        var belowX = rise ? x + gapX : x - gapX - w
        out.push({
          text: label, dim: m.role === "context", above: fitsAbove, w: w, h: h,
          x: clampX(fitsAbove ? aboveX : belowX, w),
          y: fitsAbove ? mid - gapY - h : mid + gapY
        })
      }

      out.sort(function(a, b) { return a.x - b.x })
      for (var j = 0; j < out.length; j++) {
        for (var k = 0; k < j; k++) {
          var a = out[k], b = out[j]
          if (a.above !== b.above) continue
          var overlapX = b.x < a.x + a.w + gapX && a.x < b.x + b.w + gapX
          var overlapY = b.y < a.y + a.h && a.y < b.y + b.h
          if (overlapX && overlapY) b.y = b.above ? a.y - b.h - 1 : a.y + a.h + 1
        }
      }
      return out
    }

    Canvas {
      id: wave
      anchors.fill: parent
      renderStrategy: Canvas.Cooperative

      property color ink: chart.ink
      onInkChanged: requestPaint()
      onWidthChanged: requestPaint()
      onHeightChanged: requestPaint()
      onVisibleChanged: requestPaint()

      Connections {
        target: chart
        function onDaylightChanged() { wave.requestPaint() }
      }

      onPaint: {
        var ctx = getContext("2d")
        ctx.reset()
        var curve = chart.daylight
        if (!curve || width <= 0 || height <= 0) return

        var pad = Style.space(6)
        var mid = height / 2
        var amp = Math.max(1, mid - pad)
        var steps = 120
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

    // Click: flip the labels. Drag: slide the timeline under the pointer, up
    // to a chart width and a bit (Sun.SCRUB_REACH) either way, so a drag can
    // run edge to edge; letting go eases back to now.
    MouseArea {
      id: scrub
      anchors.fill: parent
      preventStealing: true
      cursorShape: dragging ? Qt.ClosedHandCursor : Qt.PointingHandCursor

      property real pressX: 0
      property real pressShift: 0
      property bool dragging: false

      onPressed: function(mouse) {
        settle.stop()
        pressX = mouse.x
        pressShift = chart.shiftMs
        dragging = false
      }
      onPositionChanged: function(mouse) {
        var dx = mouse.x - pressX
        if (!dragging && Math.abs(dx) < Style.space(4)) return
        dragging = true
        var curve = chart.restingDaylight
        if (!curve || width <= 0) return
        // The content follows the pointer: dragging right shows earlier.
        var span = curve.windowEnd - curve.windowStart
        var msPerPx = span / width
        var limit = span * Sun.SCRUB_REACH
        chart.shiftMs = Math.max(-limit, Math.min(limit, pressShift - dx * msPerPx))
      }
      onReleased: {
        if (dragging) settle.restart()
        else chart.toggled()
        dragging = false
      }
      onCanceled: {
        dragging = false
        settle.restart()
      }
    }

    Repeater {
      model: plot.labels

      Text {
        required property var modelData
        x: modelData.x
        y: modelData.y
        textFormat: Text.PlainText
        text: modelData.text
        color: chart.ink
        opacity: modelData.dim ? 0.62 : 1
        font.family: chart.fontFamily
        font.pixelSize: Style.font.bodySmall
      }
    }
  }
}
