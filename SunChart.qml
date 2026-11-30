import QtQuick
import qs.Commons
import "Sun.js" as Sun

// Day and night as a wave crossing a dotted horizon at each sunrise and
// sunset. Each crossing is labeled in the two quadrants the wave leaves
// empty beside it:
//
//   sunrise:  clock above-left, "in/ago" below-right
//   sunset:   clock above-right, "in/ago" below-left
Column {
  id: chart

  // Open-Meteo daily response with sunrise/sunset and past_days=1.
  property var report: null
  property double nowMs: Date.now()
  // The bar, for its foreground color and font.
  property var bar: null

  readonly property var daylight: Sun.daylightCurve(report, nowMs)
  readonly property color ink: bar ? bar.foreground : "#ffffff"
  readonly property string fontFamily: bar ? bar.fontFamily : Style.font.family

  visible: !!daylight
  spacing: Style.space(6)

  FontMetrics {
    id: clockMetrics
    font.family: chart.fontFamily
    font.pixelSize: Style.font.bodySmall
  }

  FontMetrics {
    id: whenMetrics
    font.family: chart.fontFamily
    font.pixelSize: Style.font.caption
  }

  Item {
    id: plot
    anchors.left: parent.left
    anchors.right: parent.right
    anchors.leftMargin: Style.space(16)
    anchors.rightMargin: Style.space(16)
    height: Style.space(104)

    // Text boxes for every crossing, in plot coordinates. Labels that would
    // leave the card stop at its edge; two on the same side of the horizon
    // that would overlap stack away from it.
    readonly property var labels: {
      var curve = chart.daylight
      if (!curve || !curve.markers || width <= 0) return []
      var mid = height / 2
      var gapX = Style.space(5)
      var gapY = Style.space(3)
      var out = []
      function clampX(x, w) { return Math.max(0, Math.min(x, width - w)) }

      for (var i = 0; i < curve.markers.length; i++) {
        var m = curve.markers[i]
        var x = m.fraction * width
        var rise = m.kind === "sunrise"
        var dim = m.role === "context"

        var cw = clockMetrics.advanceWidth(m.clock)
        out.push({
          text: m.clock, primary: true, dim: dim, above: true,
          x: clampX(rise ? x - gapX - cw : x + gapX, cw), w: cw,
          y: mid - gapY - clockMetrics.height, h: clockMetrics.height
        })

        var ww = whenMetrics.advanceWidth(m.when)
        out.push({
          text: m.when, primary: false, dim: dim, above: false,
          x: clampX(rise ? x + gapX : x - gapX - ww, ww), w: ww,
          y: mid + gapY, h: whenMetrics.height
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

    Repeater {
      model: plot.labels

      Text {
        required property var modelData
        x: modelData.x
        y: modelData.y
        textFormat: Text.PlainText
        text: modelData.text
        color: modelData.primary ? chart.ink : Qt.darker(chart.ink, 1.5)
        opacity: modelData.dim ? 0.62 : 1
        font.family: chart.fontFamily
        font.pixelSize: modelData.primary ? Style.font.bodySmall : Style.font.caption
      }
    }
  }

  Text {
    anchors.horizontalCenter: parent.horizontalCenter
    textFormat: Text.PlainText
    text: chart.daylight ? chart.daylight.phase : ""
    color: Qt.darker(chart.ink, 1.35)
    font.family: chart.fontFamily
    font.pixelSize: Style.font.caption
  }
}
