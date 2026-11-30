import QtQuick
import qs.Commons

// The moon's phase in a line: a small disc lit as the moon is now (as seen
// from the northern hemisphere), then e.g. "Waxing crescent · 35% lit · full
// moon in 9d".
Row {
  id: line

  // 0 new, 0.25 first quarter, 0.5 full, 0.75 last quarter.
  property real age: 0
  property string text: ""
  // The bar, for its foreground color and font.
  property var bar: null

  readonly property color ink: bar ? bar.foreground : "#ffffff"
  spacing: Style.space(8)

  Canvas {
    id: disc
    width: Style.space(14)
    height: width
    anchors.verticalCenter: parent.verticalCenter
    renderStrategy: Canvas.Cooperative

    property real age: line.age
    property color ink: line.ink
    onAgeChanged: requestPaint()
    onInkChanged: requestPaint()

    onPaint: {
      var ctx = getContext("2d")
      ctx.reset()
      var r = width / 2 - 1
      var cx = width / 2
      var cy = height / 2

      ctx.beginPath()
      ctx.arc(cx, cy, r, 0, Math.PI * 2)
      ctx.fillStyle = Util.alpha(ink, 0.16)
      ctx.fill()

      // The lit part: the limb on the lit side, then the terminator back, a
      // half-ellipse whose width follows the phase. Waxing is lit on the
      // right, waning on the left.
      var waxing = age < 0.5
      var side = waxing ? 1 : -1
      var k = waxing ? Math.cos(2 * Math.PI * age) : -Math.cos(2 * Math.PI * (age - 0.5))
      var steps = 32
      ctx.beginPath()
      for (var i = 0; i <= steps; i++) {
        var a = Math.PI * i / steps
        var x = cx + side * r * Math.sin(a)
        var y = cy - r * Math.cos(a)
        if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y)
      }
      for (var j = steps; j >= 0; j--) {
        var b = Math.PI * j / steps
        ctx.lineTo(cx + side * k * r * Math.sin(b), cy - r * Math.cos(b))
      }
      ctx.closePath()
      ctx.fillStyle = Util.alpha(ink, 0.9)
      ctx.fill()
    }
  }

  Text {
    anchors.verticalCenter: parent.verticalCenter
    textFormat: Text.PlainText
    text: line.text
    color: Qt.darker(line.ink, 1.35)
    font.family: line.bar ? line.bar.fontFamily : Style.font.family
    font.pixelSize: Style.font.bodySmall
  }
}
