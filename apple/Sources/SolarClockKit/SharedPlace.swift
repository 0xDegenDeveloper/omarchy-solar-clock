import Foundation

/// The place and view the menu bar app and the desktop widget both read.
/// The app writes it. The widget is sandboxed, so the file lives in the
/// shared group container, with the same path as a fallback.
public enum SharedPlace {
    public static let groupID = "group.io.github.0xdegendeveloper.solar-clock"

    public struct Record: Codable, Equatable {
        public var name: String
        public var latitude: Double?
        public var longitude: Double?
        public var zone: String
        public var view: String

        public init(name: String, latitude: Double?, longitude: Double?, zone: String, view: String) {
            self.name = name
            self.latitude = latitude
            self.longitude = longitude
            self.zone = zone
            self.view = view
        }
    }

    /// The unsandboxed app can write into the widget's container. An ad-hoc
    /// signature does not get a real app-group grant, so that path is the one
    /// the widget can actually read.
    public static func locations() -> [URL] {
        let home = FileManager.default.homeDirectoryForCurrentUser
        var urls = [
            home.appendingPathComponent("Library/Group Containers/\(groupID)/widget.json"),
            home.appendingPathComponent("Library/Containers/io.github.0xdegendeveloper.solar-clock.mac.widget/Data/Library/Application Support/Solar Clock/widget.json"),
        ]
        if let container = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: groupID) {
            urls.insert(container.appendingPathComponent("widget.json"), at: 0)
        }
        if let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first {
            urls.append(support.appendingPathComponent("Solar Clock/widget.json"))
        }
        return urls
    }

    public static func save(_ record: Record) {
        guard let data = try? JSONEncoder().encode(record) else { return }
        for url in locations() {
            do {
                try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
                try data.write(to: url)
            } catch {
                NSLog("Solar Clock: could not write %@ (%@)", url.path, error.localizedDescription)
            }
        }
    }

    public static func load() -> Record? {
        for url in locations() {
            guard let data = try? Data(contentsOf: url),
                  let record = try? JSONDecoder().decode(Record.self, from: data) else { continue }
            return record
        }
        return nil
    }
}
