import AppKit
import SwiftUI

/// The horizon wave. Layout follows `omarchy/HorizonChart.qml`: labels sit in the
/// empty corner beside a crossing, and drop below the horizon when they would clip.
struct ChartView: View {
    @ObservedObject var model: ClockModel

    private let plotHeight: CGFloat = 112

    var body: some View {
        Canvas { context, size in
            draw(snapshot: model.snapshot, in: context, size: size)
        }
        .frame(height: plotHeight)
        .overlay(ChartEvents(model: model))
    }

    private func draw(snapshot: Snapshot, in context: GraphicsContext, size: CGSize) {
        guard snapshot.heights.count > 1, size.width > 0, size.height > 0 else { return }
        let width = size.width
        let height = size.height
        let pad: CGFloat = 6
        let mid = height / 2
        let amp = max(1, mid - pad)
        let steps = snapshot.heights.count - 1
        let pts: [(x: CGFloat, y: CGFloat, h: CGFloat)] = snapshot.heights.enumerated().map { index, h in
            let fraction = CGFloat(index) / CGFloat(steps)
            return (fraction * width, mid - h * amp, h)
        }
        let ink = Color.primary

        func lobe(_ above: Bool) -> Path {
            var path = Path()
            var drawing = false
            for point in pts {
                let inside = above ? point.h >= 0 : point.h <= 0
                if inside {
                    if !drawing {
                        path.move(to: CGPoint(x: point.x, y: mid))
                        drawing = true
                    }
                    path.addLine(to: CGPoint(x: point.x, y: point.y))
                } else if drawing {
                    path.addLine(to: CGPoint(x: point.x, y: mid))
                    drawing = false
                }
            }
            if drawing, let last = pts.last {
                path.addLine(to: CGPoint(x: last.x, y: mid))
            }
            return path
        }
        context.fill(lobe(true), with: .color(ink.opacity(0.16)))
        context.fill(lobe(false), with: .color(ink.opacity(0.10)))

        var horizon = Path()
        horizon.move(to: CGPoint(x: 0, y: mid))
        horizon.addLine(to: CGPoint(x: width, y: mid))
        context.stroke(horizon, with: .color(ink.opacity(0.45)), style: StrokeStyle(lineWidth: 1, dash: [1.5, 4]))

        var wave = Path()
        wave.move(to: CGPoint(x: pts[0].x, y: pts[0].y))
        for point in pts.dropFirst() {
            wave.addLine(to: CGPoint(x: point.x, y: point.y))
        }
        context.stroke(wave, with: .color(ink.opacity(0.9)), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))

        let labels = layoutLabels(snapshot: snapshot, width: width, height: height)
        var measures = Path()
        for label in labels {
            guard let measure = label.measure else { continue }
            let ly = (label.y + label.h / 2).rounded() + 0.5
            let tick: CGFloat = 3
            let gap: CGFloat = 4
            measures.move(to: CGPoint(x: measure.from, y: ly))
            measures.addLine(to: CGPoint(x: max(measure.from, label.x - gap), y: ly))
            measures.move(to: CGPoint(x: min(measure.to, label.x + label.w + gap), y: ly))
            measures.addLine(to: CGPoint(x: measure.to, y: ly))
            measures.move(to: CGPoint(x: measure.from, y: ly - tick))
            measures.addLine(to: CGPoint(x: measure.from, y: ly + tick))
            measures.move(to: CGPoint(x: measure.to, y: ly - tick))
            measures.addLine(to: CGPoint(x: measure.to, y: ly + tick))
        }
        context.stroke(measures, with: .color(ink.opacity(0.55)), lineWidth: 1)

        if let fraction = snapshot.nowFraction, let point = point(at: fraction, pts: pts, steps: steps) {
            let dot = Path(ellipseIn: CGRect(x: point.x - 4, y: point.y - 4, width: 8, height: 8))
            context.fill(dot, with: .color(ink))
        }

        for label in labels {
            var text = context
            text.opacity = label.dim ? 0.62 : 1
            text.draw(
                Text(label.text).font(.system(size: 11)),
                at: CGPoint(x: label.x, y: label.y),
                anchor: .topLeading
            )
        }
    }

    private func point(at fraction: CGFloat, pts: [(x: CGFloat, y: CGFloat, h: CGFloat)], steps: Int) -> (x: CGFloat, y: CGFloat)? {
        guard steps > 0 else { return nil }
        let scaled = min(CGFloat(steps), max(0, fraction * CGFloat(steps)))
        let index = min(steps - 1, Int(scaled))
        let t = scaled - CGFloat(index)
        let a = pts[index]
        let b = pts[index + 1]
        return (a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }
}

private struct LaidLabel {
    var text: String
    var dim: Bool
    var above: Bool
    var x, y, w, h: CGFloat
    var measure: (from: CGFloat, to: CGFloat)?
}

private func layoutLabels(snapshot: Snapshot, width: CGFloat, height: CGFloat) -> [LaidLabel] {
    let font = NSFont.systemFont(ofSize: 11)
    let textHeight = font.ascender - font.descender
    let mid = height / 2
    let pad: CGFloat = 6
    let gapX: CGFloat = 5
    let gapY: CGFloat = 3
    func widthOf(_ text: String) -> CGFloat {
        (text as NSString).size(withAttributes: [.font: font]).width
    }
    func clampX(_ x: CGFloat, _ w: CGFloat) -> CGFloat {
        min(max(0, x), max(0, width - w))
    }

    var labels: [LaidLabel] = []
    if snapshot.labelMode == .sections {
        for section in snapshot.sections {
            let w = widthOf(section.text)
            let center = CGFloat(section.a + section.b) / 2 * width
            labels.append(LaidLabel(
                text: section.text,
                dim: false,
                above: !section.day,
                x: clampX(center - w / 2, w),
                y: section.day ? mid + gapY : mid - gapY - textHeight,
                w: w,
                h: textHeight,
                measure: (CGFloat(section.a) * width, CGFloat(section.b) * width)
            ))
        }
        return labels
    }

    for marker in snapshot.markers {
        let x = CGFloat(marker.fraction) * width
        if let text = marker.text {
            let w = widthOf(text)
            let peak = marker.place == "peak"
            labels.append(LaidLabel(
                text: text,
                dim: marker.role == "context",
                above: peak,
                x: clampX(x - w / 2, w),
                y: peak ? pad + gapY * 2 : height - pad - gapY * 2 - textHeight,
                w: w,
                h: textHeight,
                measure: nil
            ))
            continue
        }
        let rise = marker.kind.contains("rise")
        let text = snapshot.labelMode == .when ? marker.when : marker.clock
        let w = widthOf(text)
        let aboveX = rise ? x - gapX - w : x + gapX
        let fitsAbove = aboveX >= 0 && aboveX + w <= width
        let belowX = rise ? x + gapX : x - gapX - w
        labels.append(LaidLabel(
            text: text,
            dim: marker.role == "context",
            above: fitsAbove,
            x: clampX(fitsAbove ? aboveX : belowX, w),
            y: fitsAbove ? mid - gapY - textHeight : mid + gapY,
            w: w,
            h: textHeight,
            measure: nil
        ))
    }

    labels.sort { $0.x < $1.x }
    for j in labels.indices {
        for k in labels.indices where k < j {
            let a = labels[k]
            let b = labels[j]
            if a.above != b.above { continue }
            let overlapX = b.x < a.x + a.w + gapX && a.x < b.x + b.w + gapX
            let overlapY = b.y < a.y + a.h && a.y < b.y + b.h
            if overlapX && overlapY {
                labels[j].y = b.above ? a.y - b.h - 1 : a.y + a.h + 1
            }
        }
    }
    return labels
}

/// Click switches views, right-click toggles the alternate, drag and scroll scrub.
private struct ChartEvents: NSViewRepresentable {
    var model: ClockModel

    func makeNSView(context: Context) -> EventView {
        let view = EventView()
        view.model = model
        return view
    }

    func updateNSView(_ view: EventView, context: Context) {
        view.model = model
    }
}

private final class EventView: NSView {
    var model: ClockModel?
    private var dragging = false

    override var acceptsFirstResponder: Bool { true }
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
    override var mouseDownCanMoveWindow: Bool { false }

    override func resetCursorRects() {
        addCursorRect(bounds, cursor: dragging ? .closedHand : .pointingHand)
    }

    override func mouseDown(with event: NSEvent) {
        let start = convert(event.locationInWindow, from: nil).x
        dragging = false
        model?.beginScrub()
        window?.invalidateCursorRects(for: self)
        window?.trackEvents(matching: [.leftMouseDragged, .leftMouseUp], timeout: .infinity, mode: .eventTracking) { event, stop in
            guard let event else { return }
            if event.type == .leftMouseDragged {
                let x = self.convert(event.locationInWindow, from: nil).x
                let dx = x - start
                if abs(dx) >= 4 { self.dragging = true }
                if self.dragging, self.bounds.width > 0 {
                    self.model?.drag(to: dx / self.bounds.width)
                }
            } else {
                stop.pointee = true
                let wasDragging = self.dragging
                self.dragging = false
                self.window?.invalidateCursorRects(for: self)
                if wasDragging { self.model?.endScrub() }
                else { self.model?.nextView() }
            }
        }
    }

    override func rightMouseDown(with event: NSEvent) {}

    override func rightMouseUp(with event: NSEvent) {
        model?.toggleAlt()
    }

    override func scrollWheel(with event: NSEvent) {
        // Momentum is the coast after a trackpad flick. The chart eases back on its own.
        if event.momentumPhase.contains(.began) || event.momentumPhase.contains(.changed) { return }
        if event.phase.contains(.ended) || event.phase.contains(.cancelled) || event.momentumPhase.contains(.ended) {
            model?.endScrub()
            return
        }
        guard bounds.width > 0 else { return }
        let delta = abs(event.scrollingDeltaX) >= abs(event.scrollingDeltaY) ? event.scrollingDeltaX : event.scrollingDeltaY
        guard delta != 0 else { return }
        model?.scroll(by: delta / bounds.width)
        // A mouse wheel has no gesture phase. Ease back shortly after the last tick.
        if event.phase.isEmpty { model?.scheduleEndScrub() }
    }
}
