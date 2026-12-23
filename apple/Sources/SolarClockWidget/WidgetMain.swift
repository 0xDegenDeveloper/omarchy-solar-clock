import JavaScriptCore
import SolarClockKit
import SwiftUI
import WidgetKit

struct ClockEntry: TimelineEntry {
    let date: Date
    let place: String
    let line: String
    let heights: [Double]
    let nowFraction: Double?
}

enum WidgetKind {
    case sun
    case moon
    case phase
}

struct ClockProvider: TimelineProvider {
    var kind: WidgetKind

    func placeholder(in context: Context) -> ClockEntry {
        let line: String
        switch kind {
        case .sun: line = "Solar noon tomorrow 12:00 PM"
        case .moon: line = "Lunar noon tomorrow 6:00 AM"
        case .phase: line = "53% · 8 days until new moon"
        }
        return ClockEntry(date: Date(), place: "Hippie Widgets", line: line, heights: placeholderWave, nowFraction: 0.4)
    }

    func getSnapshot(in context: Context, completion: @escaping (ClockEntry) -> Void) {
        completion(currentEntry())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<ClockEntry>) -> Void) {
        let entry = currentEntry()
        let next = Date().addingTimeInterval(15 * 60)
        completion(Timeline(entries: [entry], policy: .after(next)))
    }

    private func currentEntry() -> ClockEntry {
        guard let record = SharedPlace.load(),
              let lat = record.latitude, let lon = record.longitude else {
            return ClockEntry(date: Date(), place: "Hippie Widgets", line: "Open Hippie Widgets and choose a place.", heights: [], nowFraction: nil)
        }
        do {
            let engine = try Engine.load()
            let picture = WidgetPicture.make(engine: engine, kind: kind, latitude: lat, longitude: lon, zone: record.zone)
            return ClockEntry(
                date: Date(),
                place: record.name.isEmpty ? "Hippie Widgets" : record.name,
                line: picture.line,
                heights: picture.heights,
                nowFraction: picture.nowFraction
            )
        } catch {
            return ClockEntry(date: Date(), place: record.name, line: String(describing: error), heights: [], nowFraction: nil)
        }
    }
}

enum WidgetPicture {
    struct Drawn {
        var heights: [Double]
        var nowFraction: Double?
        var line: String
    }

    static func make(engine: Engine, kind: WidgetKind, latitude: Double, longitude: Double, zone identifier: String) -> Drawn {
        let now = Date().timeIntervalSince1970 * 1000
        let zone = TimeZone(identifier: identifier) ?? .current
        let offset = Double(zone.secondsFromGMT())
        switch kind {
        case .phase:
            return phase(engine: engine, now: now, offset: offset)
        case .moon:
            let report = engine.call("localReport", [latitude, longitude, now, offset])
            return moon(engine: engine, latitude: latitude, longitude: longitude, now: now, offset: offset, report: report)
        case .sun:
            let report = engine.call("localReport", [latitude, longitude, now, offset])
            let curve = engine.call("daylightCurve", [report, now, 0])
            let noon = engine.call("nextNoon", [latitude, longitude, now, offset])
            let noonAt: Any = noon.number("noonMs").map { $0 as Any } ?? NSNull()
            let line = engine.string("noonLine", [noonAt, now, offset, "Solar"])
            return Drawn(heights: heights(engine, curve: curve, sampled: false), nowFraction: fraction(curve), line: line)
        }
    }

    private static func phase(engine: Engine, now: Double, offset: Double) -> Drawn {
        let hour = (now / 3_600_000).rounded(.down) * 3_600_000
        let phases = engine.call("principalPhases", [hour - engine.phasePadMs, hour + engine.phasePadMs])
        let illumination = engine.call("phase", [now]).number("illumination") ?? 0
        let line = engine.string("cycleLine", [illumination, phases, now])
        let curve = engine.call("cycleCurve", [now, 0, phases, engine.call("makeDate", [offset])])
        return Drawn(heights: heights(engine, curve: curve, sampled: true), nowFraction: fraction(curve), line: line)
    }

    private static func moon(engine: Engine, latitude: Double, longitude: Double, now: Double, offset: Double, report: JSValue) -> Drawn {
        let resting = engine.call("daylightCurve", [report, now, 0])
        let start = resting.number("windowStart") ?? 0
        let end = resting.number("windowEnd") ?? 0
        let hour = (now / 3_600_000).rounded(.down) * 3_600_000
        let events = engine.call("moonEvents", [latitude, longitude, hour - engine.eventPadMs, hour + engine.eventPadMs])
        let clock = engine.call("makeClock", [offset])
        let when = engine.call("makeWhen", [now])
        let curve = engine.call("moonCurve", [latitude, longitude, events, start, end, now, clock, when])
        let transit = engine.call("nextTransit", [(now / 60_000).rounded(.down) * 60_000, latitude, longitude])
        let at: Any = transit.isNumber ? transit.toDouble() : NSNull()
        let line = engine.string("noonLine", [at, now, offset, "Lunar"])
        return Drawn(heights: heights(engine, curve: curve, sampled: true), nowFraction: fraction(curve), line: line)
    }

    private static func heights(_ engine: Engine, curve: JSValue, sampled: Bool) -> [Double] {
        if curve.isNull || curve.isUndefined { return [] }
        let name = sampled ? "sampledHeight" : "solarHeight"
        return (0...60).map { step in
            let value = engine.call(name, [curve, Double(step) / 60.0]).toDouble()
            return value.isFinite ? value : 0
        }
    }

    private static func fraction(_ curve: JSValue) -> Double? {
        guard let fraction = curve.number("nowFraction"), fraction >= 0, fraction <= 1 else { return nil }
        return fraction
    }
}

private let placeholderWave: [Double] = (0...60).map { step in
    sin(Double(step) / 60.0 * .pi * 2) * 0.7
}

struct SolarWidgetView: View {
    let entry: ClockEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(entry.place)
                .font(.system(size: family == .systemSmall ? 11 : 12, weight: .medium))
                .lineLimit(1)
            Wave(heights: entry.heights, nowFraction: entry.nowFraction)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            Text(entry.line)
                .font(.system(size: 11))
                .foregroundStyle(.secondary)
                .lineLimit(2)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .containerBackground(.regularMaterial, for: .widget)
    }
}

private struct Wave: View {
    let heights: [Double]
    let nowFraction: Double?

    var body: some View {
        Canvas { context, size in
            guard heights.count > 1, size.width > 0, size.height > 0 else { return }
            let mid = size.height / 2
            let amp = max(1, mid - 4)
            var path = Path()
            for (index, height) in heights.enumerated() {
                let x = size.width * CGFloat(index) / CGFloat(heights.count - 1)
                let y = mid - CGFloat(height) * amp
                if index == 0 { path.move(to: CGPoint(x: x, y: y)) }
                else { path.addLine(to: CGPoint(x: x, y: y)) }
            }
            var horizon = Path()
            horizon.move(to: CGPoint(x: 0, y: mid))
            horizon.addLine(to: CGPoint(x: size.width, y: mid))
            context.stroke(horizon, with: .color(.primary.opacity(0.35)), style: StrokeStyle(lineWidth: 1, dash: [1.5, 3]))
            context.stroke(path, with: .color(.primary.opacity(0.9)), style: StrokeStyle(lineWidth: 1.5, lineCap: .round, lineJoin: .round))
            if let nowFraction {
                let steps = heights.count - 1
                let scaled = min(Double(steps), max(0, nowFraction * Double(steps)))
                let index = min(steps - 1, Int(scaled))
                let t = CGFloat(scaled - Double(index))
                let y0 = mid - CGFloat(heights[index]) * amp
                let y1 = mid - CGFloat(heights[index + 1]) * amp
                let x = size.width * CGFloat(scaled) / CGFloat(steps)
                let y = y0 + (y1 - y0) * t
                let dot = CGRect(x: x - 2.5, y: y - 2.5, width: 5, height: 5)
                context.fill(Path(ellipseIn: dot), with: .color(.primary))
            }
        }
    }
}

struct SolarClockWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "SolarClock", provider: ClockProvider(kind: .sun)) { entry in
            SolarWidgetView(entry: entry)
        }
        .configurationDisplayName("Sun")
        .description("Sunrise and sunset for your place.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct LunarClockWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "LunarClock", provider: ClockProvider(kind: .moon)) { entry in
            SolarWidgetView(entry: entry)
        }
        .configurationDisplayName("Moon")
        .description("Moonrise and moonset for your place.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct MoonPhaseWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "MoonPhase", provider: ClockProvider(kind: .phase)) { entry in
            SolarWidgetView(entry: entry)
        }
        .configurationDisplayName("Moon Phase")
        .description("How much of the moon is lit, and the next phase.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

@main
struct SolarClockWidgets: WidgetBundle {
    var body: some Widget {
        SolarClockWidget()
        LunarClockWidget()
        MoonPhaseWidget()
    }
}
