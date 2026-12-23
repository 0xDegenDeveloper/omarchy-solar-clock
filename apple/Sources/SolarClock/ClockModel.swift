import Combine
import CoreLocation
import Foundation
import JavaScriptCore
import SolarClockKit
import WidgetKit

struct Place: Identifiable, Equatable {
    var name: String
    var detail: String
    var latitude: Double
    var longitude: Double
    var zone: String
    var id: String { "\(name)|\(latitude)|\(longitude)" }
}

struct Marker {
    var kind: String
    var clock: String
    var when: String
    var role: String
    var fraction: Double
    var text: String?
    var place: String?
}

struct SectionSpan {
    var day: Bool
    var a: Double
    var b: Double
    var text: String
}

enum LabelMode {
    case clock, when, sections
}

struct Snapshot {
    var heights: [CGFloat]
    var nowFraction: CGFloat?
    var markers: [Marker]
    var sections: [SectionSpan]
    var labelMode: LabelMode
    var line: String

    static let empty = Snapshot(heights: [], nowFraction: nil, markers: [], sections: [], labelMode: .clock, line: "")

    var hasCurve: Bool { heights.count > 1 }
}

/// Place, view, and the chart. The numbers come from `engine/`.
final class ClockModel: ObservableObject {
    @Published private(set) var snapshot = Snapshot.empty
    @Published private(set) var symbolName = "sun.max"
    @Published private(set) var tooltip = ""
    @Published private(set) var hasPlace = false
    @Published private(set) var suggestions: [Place] = []
    @Published var suggestionIndex = 0
    @Published var editing = false
    @Published var query = ""
    @Published private(set) var viewName = "sun"
    @Published private(set) var engineError: String?

    private let engine: Engine?
    private let locator = Locator()
    private let geocoder = CLGeocoder()
    private var source = "auto"
    private var name = ""
    private var latitude: Double?
    private var longitude: Double?
    private var zoneID = ""
    private var mode = 0
    private var alt = false
    private var shift: Double = 0
    private var pressShift: Double = 0
    private var scrubbing = false
    private var cachedHour: Double = -1
    private var cachedMoonEvents: JSValue?
    private var cachedPhases: JSValue?
    private var easeTimer: Timer?
    private var endTimer: Timer?
    private var searchTask: Task<Void, Never>?
    private var clockTimer: Timer?
    private var locationTimer: Timer?

    var placeTitle: String {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        return (trimmed.isEmpty ? "Set location" : trimmed).uppercased()
    }

    init() {
        var loaded: Engine?
        do {
            loaded = try Engine.load()
        } catch {
            engineError = String(describing: error)
        }
        engine = loaded
        viewName = UserDefaults.standard.string(forKey: "hippie-widgets.view") ?? "sun"
        if viewName != "sun" && viewName != "moon" { viewName = "sun" }
        loadPlace()
        locator.onFix = { [weak self] location in self?.applyAutomatic(location) }
        if source == "auto" { locator.request() }
        recompute()
        clockTimer = Timer.scheduledTimer(withTimeInterval: 30, repeats: true) { [weak self] _ in
            self?.recompute()
        }
        locationTimer = Timer.scheduledTimer(withTimeInterval: 3600, repeats: true) { [weak self] _ in
            guard let self, self.source == "auto" else { return }
            self.locator.request()
        }
        publishShared()
    }

    func refreshLocation() {
        if source == "auto" {
            locator.request()
        }
        recompute()
    }

    func pickView(_ name: String) {
        viewName = name == viewName ? (viewName == "sun" ? "moon" : "sun") : name
        UserDefaults.standard.set(viewName, forKey: "hippie-widgets.view")
        publishShared()
        recompute()
    }

    func nextView() {
        mode = (mode + 1) % 2
        alt = false
        recompute()
    }

    func toggleAlt() {
        guard mode == 0 else { return }
        alt.toggle()
        recompute()
    }

    func beginScrub() {
        cancelSettle()
        scrubbing = true
        pressShift = shift
    }

    func drag(to dxWidths: Double) {
        guard let engine else { return }
        let reach = engine.scrubReach
        shift = min(reach, max(-reach, pressShift - dxWidths))
        recompute()
    }

    func scroll(by dxWidths: Double) {
        guard let engine else { return }
        cancelSettle()
        scrubbing = true
        let reach = engine.scrubReach
        shift = min(reach, max(-reach, shift - dxWidths))
        recompute()
    }

    func endScrub() {
        endTimer?.invalidate()
        endTimer = nil
        scrubbing = false
        easeTimer?.invalidate()
        let start = shift
        let began = Date()
        guard abs(start) > 0.0001 else {
            shift = 0
            recompute()
            return
        }
        easeTimer = Timer.scheduledTimer(withTimeInterval: 1.0 / 60.0, repeats: true) { [weak self] timer in
            guard let self else { timer.invalidate(); return }
            let t = min(1, Date().timeIntervalSince(began) / 0.24)
            let eased = 1 - pow(1 - t, 3)
            self.shift = start * (1 - eased)
            if t >= 1 {
                self.shift = 0
                timer.invalidate()
                self.easeTimer = nil
            }
            self.recompute()
        }
    }

    func scheduleEndScrub() {
        endTimer?.invalidate()
        endTimer = Timer.scheduledTimer(withTimeInterval: 0.18, repeats: false) { [weak self] _ in
            self?.endScrub()
        }
    }

    func closeTransient() {
        cancelSettle()
        shift = 0
        mode = 0
        alt = false
        editing = false
        recompute()
    }

    func beginEditing() {
        editing = true
        query = name
        queryEdited()
    }

    func cancelEditing() {
        editing = false
        searchTask?.cancel()
    }

    func queryEdited() {
        guard let engine else { return }
        suggestionIndex = 0
        let q = query
        let offline = engine.call("searchCities", [engine.cities, q])
        suggestions = places(from: offline)
        searchTask?.cancel()
        let trimmed = q.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count >= 2 else { return }
        searchTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard let self, !Task.isCancelled else { return }
            await self.fetchOnline(trimmed)
        }
    }

    func moveSuggestion(_ delta: Int) {
        guard !suggestions.isEmpty else { return }
        suggestionIndex = min(suggestions.count - 1, max(0, suggestionIndex + delta))
    }

    func commitQuery() {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            useAutomatic()
            return
        }
        guard suggestions.indices.contains(suggestionIndex) else { return }
        pick(suggestions[suggestionIndex])
    }

    func pick(_ place: Place) {
        source = "picked"
        name = place.name
        latitude = place.latitude
        longitude = place.longitude
        zoneID = place.zone
        editing = false
        searchTask?.cancel()
        savePlace()
        recompute()
    }

    func useAutomatic() {
        source = "auto"
        zoneID = ""
        editing = false
        searchTask?.cancel()
        savePlace()
        locator.request()
        recompute()
    }

    private func cancelSettle() {
        easeTimer?.invalidate()
        easeTimer = nil
        endTimer?.invalidate()
        endTimer = nil
    }

    private func currentOffset() -> Double {
        let zone = TimeZone(identifier: zoneID) ?? .current
        return Double(zone.secondsFromGMT())
    }

    private func recompute() {
        guard let engine, let lat = latitude, let lon = longitude else {
            hasPlace = latitude != nil && longitude != nil
            if engine == nil {
                snapshot = .empty
            } else {
                hasPlace = false
                snapshot = .empty
                symbolName = "sun.max"
                tooltip = ""
            }
            return
        }
        hasPlace = true
        let now = Date().timeIntervalSince1970 * 1000
        let offset = currentOffset()
        let report = engine.call("localReport", [lat, lon, now, offset])
        guard !report.isNull, !report.isUndefined else {
            snapshot = .empty
            symbolName = "sun.max"
            tooltip = ""
            return
        }

        let event = engine.call("upcomingSunEvent", [report, now])
        if event.isNull || event.isUndefined {
            symbolName = "sun.max"
            tooltip = ""
        } else {
            // sunrise.fill / sunset.fill draw a lighter horizon and ray layer around
            // the sun. In the menu bar that layer reads as a frosted ring.
            symbolName = "sun.max"
            tooltip = engine.string("tooltip", [event, now])
        }

        let resting = engine.call("daylightCurve", [report, now, 0])
        let span = (resting.number("windowEnd") ?? 0) - (resting.number("windowStart") ?? 0)
        let shiftMs = shift * span
        let sunCurve = engine.call("daylightCurve", [report, now, shiftMs])
        let noon = engine.call("nextNoon", [lat, lon, now, offset])
        let noonAt: Any = noon.number("noonMs").map { $0 as Any } ?? NSNull()

        if viewName == "moon", mode == 1 {
            let hour = (now / 3_600_000).rounded(.down) * 3_600_000
            if cachedHour != hour || cachedPhases == nil {
                cachedHour = hour
                cachedPhases = engine.call("principalPhases", [hour - engine.phasePadMs, hour + engine.phasePadMs])
                cachedMoonEvents = nil
            }
            let phases = cachedPhases ?? engine.call("principalPhases", [hour - engine.phasePadMs, hour + engine.phasePadMs])
            let dateFn = engine.call("makeDate", [offset])
            let curve = engine.call("cycleCurve", [now, shift * engine.synodicMs, phases, dateFn])
            let illumination = engine.call("phase", [now]).number("illumination") ?? 0
            let line = engine.string("cycleLine", [illumination, phases, now])
            snapshot = picture(engine, curve: curve, sampled: true, labelMode: .clock, line: line, sections: false)
            return
        }

        if viewName == "moon" {
            let hour = (now / 3_600_000).rounded(.down) * 3_600_000
            if cachedHour != hour || cachedMoonEvents == nil {
                cachedHour = hour
                cachedMoonEvents = engine.call("moonEvents", [lat, lon, hour - engine.eventPadMs, hour + engine.eventPadMs])
                cachedPhases = nil
            }
            let events = cachedMoonEvents ?? JSValue(undefinedIn: engine.context)!
            let start = sunCurve.number("windowStart") ?? 0
            let end = sunCurve.number("windowEnd") ?? 0
            let clock = engine.call("makeClock", [offset])
            let when = engine.call("makeWhen", [now])
            let curve = engine.call("moonCurve", [lat, lon, events, start, end, now, clock, when])
            let transit = engine.call("nextTransit", [(now / 60_000).rounded(.down) * 60_000, lat, lon])
            let at: Any = transit.isNumber ? transit.toDouble() : NSNull()
            let line = engine.string("nowLine", ["Lunar", at, now, offset, alt])
            let label: LabelMode = alt ? .when : .clock
            snapshot = picture(engine, curve: curve, sampled: true, labelMode: label, line: line, sections: false)
            return
        }

        let line = mode == 1
            ? engine.string("changeLine", [noon])
            : engine.string("nowLine", ["Solar", noonAt, now, offset, alt])
        let label: LabelMode = mode == 1 ? .sections : (alt ? .when : .clock)
        snapshot = picture(engine, curve: sunCurve, sampled: false, labelMode: label, line: line, sections: mode == 1)
    }

    private func picture(_ engine: Engine, curve: JSValue, sampled: Bool, labelMode: LabelMode, line: String, sections: Bool) -> Snapshot {
        if curve.isNull || curve.isUndefined {
            return Snapshot(heights: [], nowFraction: nil, markers: [], sections: [], labelMode: labelMode, line: line)
        }
        let fn = sampled ? "sampledHeight" : "solarHeight"
        var heights: [CGFloat] = []
        heights.reserveCapacity(121)
        for step in 0...120 {
            let h = engine.call(fn, [curve, Double(step) / 120.0]).toDouble()
            heights.append(CGFloat(h.isFinite ? h : 0))
        }
        let fraction = curve.number("nowFraction")
        let nowFraction: CGFloat? = {
            guard let fraction, fraction >= 0, fraction <= 1 else { return nil }
            return CGFloat(fraction)
        }()
        let markers = curve.objectForKeyedSubscript("markers")?.items.map { item in
            Marker(
                kind: item.string("kind") ?? "",
                clock: item.string("clock") ?? "",
                when: item.string("when") ?? "",
                role: item.string("role") ?? "context",
                fraction: item.number("fraction") ?? 0,
                text: item.string("text"),
                place: item.string("place")
            )
        } ?? []
        let spans = sections ? engine.call("sections", [curve]).items.map { item in
            SectionSpan(day: item.bool("day"), a: item.number("a") ?? 0, b: item.number("b") ?? 0, text: item.string("text") ?? "")
        } : []
        return Snapshot(heights: heights, nowFraction: nowFraction, markers: markers, sections: spans, labelMode: labelMode, line: line)
    }

    private func fetchOnline(_ query: String) async {
        guard let engine else { return }
        let urlString = engine.string("geocodeUrl", [query])
        guard let url = URL(string: urlString), !urlString.isEmpty else { return }
        do {
            let (data, _) = try await URLSession.shared.data(from: url)
            let raw = String(data: data, encoding: .utf8) ?? ""
            guard self.query.trimmingCharacters(in: .whitespacesAndNewlines) == query else { return }
            let offline = engine.call("searchCities", [engine.cities, query])
            let online = engine.call("parseGeocode", [raw])
            let merged = engine.call("merge", [offline, online])
            suggestions = places(from: merged)
            if suggestionIndex >= suggestions.count { suggestionIndex = 0 }
        } catch {
            return
        }
    }

    private func places(from value: JSValue) -> [Place] {
        value.items.compactMap { item in
            guard let name = item.string("name"),
                  let latitude = item.number("latitude"),
                  let longitude = item.number("longitude") else { return nil }
            return Place(
                name: name,
                detail: item.string("description") ?? item.string("zone") ?? "",
                latitude: latitude,
                longitude: longitude,
                zone: item.string("zone") ?? ""
            )
        }
    }

    private func applyAutomatic(_ location: CLLocation) {
        guard source == "auto" else { return }
        latitude = location.coordinate.latitude
        longitude = location.coordinate.longitude
        if name.isEmpty { name = "Current location" }
        savePlace()
        recompute()
        geocoder.cancelGeocode()
        geocoder.reverseGeocodeLocation(location) { [weak self] marks, _ in
            let city = marks?.first?.locality ?? marks?.first?.name
            DispatchQueue.main.async {
                guard let self, self.source == "auto", let city, !city.isEmpty else { return }
                self.name = city
                self.savePlace()
                self.recompute()
            }
        }
    }

    private var placeURL: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return base.appendingPathComponent("Hippie Widgets/place.json")
    }

    private func loadPlace() {
        guard let data = try? Data(contentsOf: placeURL),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return }
        source = (json["source"] as? String) == "picked" ? "picked" : "auto"
        name = json["name"] as? String ?? ""
        latitude = json["latitude"] as? Double
        longitude = json["longitude"] as? Double
        zoneID = json["zone"] as? String ?? ""
    }

    private func savePlace() {
        let directory = placeURL.deletingLastPathComponent()
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        var json: [String: Any] = ["source": source, "name": name, "zone": zoneID]
        if let latitude { json["latitude"] = latitude }
        if let longitude { json["longitude"] = longitude }
        guard let data = try? JSONSerialization.data(withJSONObject: json, options: [.prettyPrinted]) else { return }
        try? data.write(to: placeURL)
        publishShared()
    }

    private func publishShared() {
        SharedPlace.save(SharedPlace.Record(
            name: name,
            latitude: latitude,
            longitude: longitude,
            zone: zoneID,
            view: viewName
        ))
        WidgetCenter.shared.reloadAllTimelines()
    }
}

private final class Locator: NSObject, CLLocationManagerDelegate {
    let manager = CLLocationManager()
    var onFix: ((CLLocation) -> Void)?

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyKilometer
    }

    func request() {
        switch manager.authorizationStatus {
        case .authorized, .authorizedAlways:
            manager.requestLocation()
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        default:
            break
        }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        if manager.authorizationStatus == .authorized || manager.authorizationStatus == .authorizedAlways {
            manager.requestLocation()
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let location = locations.last else { return }
        onFix?(location)
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}
}
