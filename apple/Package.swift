// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "SolarClock",
    platforms: [.macOS(.v14)],
    targets: [
        .executableTarget(
            name: "SolarClock",
            path: "Sources/SolarClock",
            swiftSettings: [
                .swiftLanguageMode(.v5)
            ],
            linkerSettings: [
                .linkedFramework("JavaScriptCore"),
                .linkedFramework("CoreLocation"),
            ]
        )
    ]
)
