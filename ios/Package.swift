// swift-tools-version:6.0
// Lets the shot engine be tested on a Mac with `swift test`. The app compiles the same files.
import PackageDescription

let package = Package(
    name: "CueCoachEngine",
    platforms: [.macOS(.v14), .iOS(.v18)],
    targets: [
        .target(name: "CueCoachEngine", path: "Engine"),
        .testTarget(name: "CueCoachEngineTests", dependencies: ["CueCoachEngine"], path: "EngineTests"),
    ]
)
