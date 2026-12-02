import QtQuick
import qs.Commons

// A body's path as a wave crossing a dotted horizon: the sun's day and night,
// or the moon's time up and down. Each crossing's label sits above the
// horizon on the side the wave leaves empty: left of a rise, right of a set.
//
// The chart only draws. Panel.qml owns the time window, so every chart in the
// popup shares one drag: a left click here asks for the other view (Panel.qml's
// `mode`), a right click for its alternate (`alt`), and a drag asks to slide
// the timeline, eased back on release.
Column {
  id: chart

  // { windowStart, windowEnd, nowFraction, markers: [{ kind, clock, when,
  // role, fraction }] }, from Sun.daylightCurve or Moon.moonCurve.
  property var curve: null
  // function(curve, fraction) -> height, -1 (lowest) to 1 (highest), 0 on
  // the horizon.
  property var heightAt: null
  // The bar, for its foreground color and font.
  property var bar: null
  // What the labels say: "clock" (each crossing's time), "when" (how long
  // ago or until) or "sections" (each whole day and night's length, from
  // `sections`, between measuring lines). Markers that carry their
  // own `text` (the lunar cycle's dates) show it whatever the mode.
  property string labelMode: "clock"
  // [{ day, a, b, text }] from Sun.sections, for labelMode "sections".
  property var sections: []

  // A left click (no drag) anywhere on the chart, and a right click.
  signal toggled()
  signal altToggled()
  // A drag: begun, moved by `dx` chart widths from where it began, let go.
  signal scrubStarted()
  signal scrubbed(real dx)
  signal scrubEnded()

  readonly property color ink: bar ? bar.foreground : "#ffffff"
  readonly property string fontFamily: bar ? bar.fontFamily : Style.font.family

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
    // empty corner above the horizon beside its crossing (left of a rise,
    // right of a set). When it would run off the card there, as a long
    // "15h 5m ago" does near the edge, it takes the other empty corner below
    // the horizon instead, rather than sliding over the wave. Two that still
    // overlap stack away from the horizon.
    readonly property var labels: {
      var curve = chart.curve
      if (!curve || width <= 0) return []
      var mid = height / 2
      var pad = Style.space(6)
      var gapX = Style.space(5)
      var gapY = Style.space(3)
      var h = clockMetrics.height
      var out = []
      function clampX(x, w) { return Math.max(0, Math.min(x, width - w)) }

      if (chart.labelMode === "sections") {
        // Each length sits centred on its stretch, between measuring lines:
        // a day's under the horizon, a night's over it, away from the wave.
        var list = chart.sections || []
        for (var n = 0; n < list.length; n++) {
          var sec = list[n]
          var sw = clockMetrics.advanceWidth(sec.text)
          var cx = (sec.a + sec.b) / 2 * width
          out.push({
            text: sec.text, dim: false, above: !sec.day, w: sw, h: h,
            x: clampX(cx - sw / 2, sw),
            y: sec.day ? mid + gapY : mid - gapY - h,
            measure: { from: sec.a * width, to: sec.b * width }
          })
        }
        return out
      }

      var markers = curve.markers || []
      for (var i = 0; i < markers.length; i++) {
        var m = markers[i]
        var x = m.fraction * width
        if (m.text !== undefined) {
          // Under a peak or over a trough, centred.
          var tw = clockMetrics.advanceWidth(m.text)
          var peak = m.place === "peak"
          out.push({
            text: m.text, dim: m.role === "context", above: peak, w: tw, h: h,
            x: clampX(x - tw / 2, tw),
            y: peak ? pad + gapY * 2 : height - pad - gapY * 2 - h
          })
          continue
        }
        var rise = m.kind.indexOf("rise") !== -1
        var label = chart.labelMode === "when" ? m.when : m.clock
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
        function onCurveChanged() { wave.requestPaint() }
      }
      Connections {
        target: plot
        function onLabelsChanged() { wave.requestPaint() }
      }

      onPaint: {
        var ctx = getContext("2d")
        ctx.reset()
        var curve = chart.curve
        if (!curve || !chart.heightAt || width <= 0 || height <= 0) return

        var pad = Style.space(6)
        var mid = height / 2
        var amp = Math.max(1, mid - pad)
        var steps = 120
        function xAt(fraction) { return fraction * width }
        function heightAt(fraction) { return chart.heightAt(curve, fraction) }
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

        // Measuring lines for a length: from its start to the text and from
        // the text to its end, with a tick at each end.
        var labels = plot.labels
        ctx.strokeStyle = Util.alpha(ink, 0.55)
        ctx.lineWidth = 1
        for (var l = 0; l < labels.length; l++) {
          var lab = labels[l]
          if (!lab.measure) continue
          var ly = Math.round(lab.y + lab.h / 2) + 0.5
          var tick = Style.space(3)
          var gap = Style.space(4)
          ctx.beginPath()
          ctx.moveTo(lab.measure.from, ly)
          ctx.lineTo(Math.max(lab.measure.from, lab.x - gap), ly)
          ctx.moveTo(Math.min(lab.measure.to, lab.x + lab.w + gap), ly)
          ctx.lineTo(lab.measure.to, ly)
          ctx.moveTo(lab.measure.from, ly - tick)
          ctx.lineTo(lab.measure.from, ly + tick)
          ctx.moveTo(lab.measure.to, ly - tick)
          ctx.lineTo(lab.measure.to, ly + tick)
          ctx.stroke()
        }

        if (curve.nowFraction >= 0 && curve.nowFraction <= 1) {
          ctx.beginPath()
          ctx.arc(xAt(curve.nowFraction), yAt(curve.nowFraction), Style.space(4), 0, Math.PI * 2)
          ctx.fillStyle = ink
          ctx.fill()
        }
      }
    }

    // Left: click for the other view, drag to slide the timeline. Right:
    // click for the view's alternate.
    MouseArea {
      anchors.fill: parent
      acceptedButtons: Qt.LeftButton | Qt.RightButton
      preventStealing: true
      cursorShape: dragging ? Qt.ClosedHandCursor : Qt.PointingHandCursor

      property real pressX: 0
      property bool dragging: false
      property bool rightPress: false

      onPressed: function(mouse) {
        rightPress = mouse.button === Qt.RightButton
        dragging = false
        if (rightPress) return
        pressX = mouse.x
        chart.scrubStarted()
      }
      onPositionChanged: function(mouse) {
        if (rightPress) return
        var dx = mouse.x - pressX
        if (!dragging && Math.abs(dx) < Style.space(4)) return
        dragging = true
        if (width > 0) chart.scrubbed(dx / width)
      }
      onReleased: {
        if (rightPress) chart.altToggled()
        else if (dragging) chart.scrubEnded()
        else chart.toggled()
        dragging = false
        rightPress = false
      }
      onCanceled: {
        if (!rightPress) chart.scrubEnded()
        dragging = false
        rightPress = false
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
