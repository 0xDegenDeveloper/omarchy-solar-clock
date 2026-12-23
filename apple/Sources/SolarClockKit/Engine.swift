import Foundation
import JavaScriptCore

public enum EngineError: Error, CustomStringConvertible {
    case missingEngine
    case script(String, String)
    case missing(String)

    public var description: String {
        switch self {
        case .missingEngine:
            return "Could not find engine/ next to this app."
        case .script(let name, let message):
            return "\(name): \(message)"
        case .missing(let name):
            return "The engine did not define \(name)."
        }
    }
}

/// The shared astronomy scripts, evaluated once in JavaScriptCore.
public final class Engine {
    public let context: JSContext
    public let cities: JSValue
    public let scrubReach: Double
    public let synodicMs: Double
    public let eventPadMs: Double
    public let phasePadMs: Double

    public static func load() throws -> Engine {
        guard let root = findRoot() else { throw EngineError.missingEngine }
        return try Engine(root: root)
    }

    /// The copy bundled with this process, then a checkout.
    /// The bundle has to win. The widget is sandboxed, and the source path
    /// baked in at compile time points at the repo, which it is not allowed to read.
    private static func findRoot() -> URL? {
        if let bundled = Bundle.main.resourceURL?.appendingPathComponent("engine/Sun.js"),
           FileManager.default.fileExists(atPath: bundled.path) {
            return bundled.deletingLastPathComponent()
        }
        let executable = URL(fileURLWithPath: CommandLine.arguments[0])
            .resolvingSymlinksInPath()
            .deletingLastPathComponent()
        let source = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        if let found = walk(from: executable) { return found }
        if let found = walk(from: source) { return found }
        return nil
    }

    private static func walk(from start: URL) -> URL? {
        var url = start
        for _ in 0..<10 {
            let candidate = url.appendingPathComponent("engine/Sun.js")
            if FileManager.default.fileExists(atPath: candidate.path) {
                return url.appendingPathComponent("engine")
            }
            let parent = url.deletingLastPathComponent()
            if parent.path == url.path { break }
            url = parent
        }
        return nil
    }

    private init(root: URL) throws {
        guard let context = JSContext() else { throw EngineError.missing("JSContext") }
        self.context = context
        context.exceptionHandler = { _, value in
            NSLog("Hippie Widgets: %@", value?.toString() ?? "JavaScript error")
        }

        for name in ["Astro.js", "Moon.js", "Sun.js", "Places.js"] {
            let url = root.appendingPathComponent(name)
            let source = try String(contentsOf: url, encoding: .utf8)
            context.evaluateScript(source, withSourceURL: url)
            if let exception = context.exception {
                let message = exception.toString() ?? "error"
                context.exception = nil
                throw EngineError.script(name, message)
            }
        }
        guard context.objectForKeyedSubscript("daylightCurve")?.isUndefined == false else {
            throw EngineError.missing("daylightCurve")
        }

        context.evaluateScript("""
        function makeClock(offset) {
          return function(ms) { return clockFromMs(ms, offset); };
        }
        function makeWhen(now) {
          return function(ms) { return relativeWhen(ms - now, ms > now); };
        }
        function makeDate(offset) {
          var months = ["Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec"];
          return function(ms) {
            var d = new Date(ms + offset * 1000);
            return months[d.getUTCMonth()] + " " + d.getUTCDate();
          };
        }
        """)

        let reach = context.objectForKeyedSubscript("SCRUB_REACH")
        scrubReach = (reach?.isNumber == true) ? reach!.toDouble() : 1.2
        let synodic = context.objectForKeyedSubscript("SYNODIC_MS")
        synodicMs = (synodic?.isNumber == true) ? synodic!.toDouble() : 29.530588853 * 86_400_000
        let eventPad = context.objectForKeyedSubscript("EVENT_PAD_MS")
        eventPadMs = (eventPad?.isNumber == true) ? eventPad!.toDouble() : 8 * 86_400_000
        let phasePad = context.objectForKeyedSubscript("PHASE_PAD_MS")
        phasePadMs = (phasePad?.isNumber == true) ? phasePad!.toDouble() : 150 * 86_400_000

        let raw = try String(contentsOf: root.appendingPathComponent("cities.json"), encoding: .utf8)
        cities = context.objectForKeyedSubscript("parseCities")?.call(withArguments: [raw])
            ?? JSValue(undefinedIn: context)!
    }

    @discardableResult
    public func call(_ name: String, _ args: [Any]) -> JSValue {
        let fn = context.objectForKeyedSubscript(name)
        let result = fn?.call(withArguments: args) ?? JSValue(undefinedIn: context)!
        if context.exception != nil {
            NSLog("Hippie Widgets: %@ %@", name, context.exception?.toString() ?? "")
            context.exception = nil
        }
        return result
    }

    public func string(_ name: String, _ args: [Any]) -> String {
        let value = call(name, args)
        if value.isUndefined || value.isNull { return "" }
        return value.toString() ?? ""
    }
}

public extension JSValue {
    func string(_ key: String) -> String? {
        guard let value = objectForKeyedSubscript(key), !value.isUndefined, !value.isNull else { return nil }
        return value.toString()
    }

    func number(_ key: String) -> Double? {
        guard let value = objectForKeyedSubscript(key), !value.isUndefined, !value.isNull else { return nil }
        let number = value.toDouble()
        return number.isFinite ? number : nil
    }

    func bool(_ key: String) -> Bool {
        objectForKeyedSubscript(key)?.toBool() ?? false
    }

    var items: [JSValue] {
        guard isArray else { return [] }
        let count = Int(objectForKeyedSubscript("length").toInt32())
        return (0..<count).compactMap { objectAtIndexedSubscript($0) }
    }
}
