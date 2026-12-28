import XCTest

/// The app with a made-up diary. The real one is never touched.
@MainActor
func launchDiary(_ kind: String, _ options: [String: String] = [:], textSize: String? = nil) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchEnvironment = options.merging(["DIARY": kind]) { $1 }
    if let textSize { app.launchArguments = ["-UIPreferredContentSizeCategoryName", textSize] }
    app.launch()
    return app
}

extension XCUIApplication {
    /// Any element: a SwiftUI view changes its type more often than its name.
    func item(_ id: String) -> XCUIElement { descendants(matching: .any)[id].firstMatch }

    /// Scrolls until the element can be tapped.
    @discardableResult
    func find(_ id: String, file: StaticString = #filePath, line: UInt = #line) -> XCUIElement {
        let element = item(id)
        // Clear of the bar at the bottom, or a tap goes to it
        let limit = windows.firstMatch.frame.maxY - 100
        for _ in 0..<8 where !element.isHittable || element.frame.midY > limit { swipeUp(velocity: .slow) }
        XCTAssertTrue(element.isHittable, "\(id) is not on the screen", file: file, line: line)
        return element
    }
}
