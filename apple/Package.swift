// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "SolarClock",
    platforms: [.macOS(.v14)],
    targets: [
        .target(
            name: "SolarClockKit",
            path: "Sources/SolarClockKit",
            swiftSettings: [
                .swiftLanguageMode(.v5)
            ],
            linkerSettings: [
                .linkedFramework("JavaScriptCore"),
            ]
        ),
        .executableTarget(
            name: "SolarClock",
            dependencies: ["SolarClockKit"],
            path: "Sources/SolarClock",
            swiftSettings: [
                .swiftLanguageMode(.v5)
            ],
            linkerSettings: [
                .linkedFramework("JavaScriptCore"),
                .linkedFramework("CoreLocation"),
                .linkedFramework("WidgetKit"),
            ]
        ),
        .executableTarget(
            name: "SolarClockWidget",
            dependencies: ["SolarClockKit"],
            path: "Sources/SolarClockWidget",
            swiftSettings: [
                .swiftLanguageMode(.v5)
            ],
            linkerSettings: [
                .linkedFramework("WidgetKit"),
                .linkedFramework("SwiftUI"),
                // macOS 27 WidgetKit extensions have to start at Foundation's
                // extension entry. The Swift @main path calls ExtensionFoundation
                // before the main actor exists and the process traps, so the
                // widget never appears in the gallery. -u _main keeps the widget
                // code from being stripped once that entry point is no longer used.
                .unsafeFlags([
                    "-Xlinker", "-e",
                    "-Xlinker", "_NSExtensionMain",
                    "-Xlinker", "-u",
                    "-Xlinker", "_main",
                ]),
            ]
        ),
    ]
)
