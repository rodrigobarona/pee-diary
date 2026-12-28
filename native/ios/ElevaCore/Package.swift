// swift-tools-version: 6.0
import PackageDescription

// Everything in Eleva Diary that is not a screen: the diary's rules, its
// storage, the files it exports and the PDF report. It has no dependencies
// and also builds for macOS, so `swift test` runs without a simulator.
let package = Package(
    name: "ElevaCore",
    defaultLocalization: "en",
    platforms: [.iOS(.v18), .macOS(.v15)],
    products: [.library(name: "ElevaCore", targets: ["ElevaCore"])],
    targets: [
        .target(name: "ElevaCore", resources: [.process("Resources")]),
        .testTarget(name: "ElevaCoreTests", dependencies: ["ElevaCore"]),
    ]
)
