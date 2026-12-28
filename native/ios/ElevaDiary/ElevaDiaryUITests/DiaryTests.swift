import XCTest

@MainActor
final class DiaryTests: XCTestCase {
    override func setUp() async throws { continueAfterFailure = false }

    func testTheFirstLaunchReachesTheDiaryThroughTheTerms() {
        let app = launchDiary("new")
        XCTAssertTrue(app.item("onboarding-title-0").waitForExistence(timeout: 10))
        app.item("onboarding-skip").tap()
        XCTAssertTrue(app.item("onboarding-get-started").waitForExistence(timeout: 5))
        app.item("onboarding-back").tap()
        XCTAssertTrue(app.item("onboarding-next").waitForExistence(timeout: 5))
        app.item("onboarding-next").tap()
        app.item("onboarding-get-started").tap()
        XCTAssertTrue(app.item("today-scroll").waitForExistence(timeout: 5))
    }

    func testLogsADrinkEditsItAndDeletesIt() {
        let app = launchDiary("empty")
        app.openForm("fluid")
        app.item("drink-coffee").tap()
        app.item("form-save").tap()
        app.item("tab-history").tap()
        let entry = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Coffee'")).firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 5))
        entry.tap()

        app.item("drink-tea").tap()
        app.item("form-save").tap()
        let edited = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Tea' AND label CONTAINS 'Edited'")).firstMatch
        XCTAssertTrue(edited.waitForExistence(timeout: 5))
        edited.tap()

        app.find("form-delete").tap()
        app.alerts.buttons["Delete"].tap()
        XCTAssertTrue(app.staticTexts["No entries for this day"].waitForExistence(timeout: 5))
    }

    func testAsksBeforeDiscardingChanges() {
        let app = launchDiary("empty")
        app.openForm("urination")
        app.switches["form-had-pain"].firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        app.item("form-cancel").tap()
        app.alerts.buttons["Keep Editing"].tap()
        // A swipe asks the same
        let title = app.navigationBars["Log Bathroom Visit"].coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        title.press(forDuration: 0.1, thenDragTo: title.withOffset(CGVector(dx: 0, dy: 600)), withVelocity: .fast, thenHoldForDuration: 0)
        XCTAssertTrue(app.alerts.buttons["Discard"].waitForExistence(timeout: 5))
        app.alerts.buttons["Discard"].tap()
        XCTAssertTrue(app.item("form-save").waitForNonExistence(timeout: 5))
    }

    func testARefusedAmountStaysInTheForm() {
        let app = launchDiary("empty")
        app.openForm("fluid")
        app.find("form-amount")
        app.item("form-exact-amount-toggle").tap()
        let field = app.textFields["form-exact-amount"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        // The keyboard is already open for it
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
        field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 4))
        app.item("form-save").tap()
        XCTAssertTrue(app.alerts.staticTexts["Enter an amount above 0 ml."].waitForExistence(timeout: 5))
        app.alerts.buttons.firstMatch.tap()
        XCTAssertTrue(app.item("form-save").exists)
    }

    func testTodayOpensHistoryWithAFilter() {
        let app = launchDiary("demo")
        app.item("today-total-fluid").tap()
        app.buttons["View in History"].firstMatch.tap()
        XCTAssertTrue(app.item("filter-fluid").waitForExistence(timeout: 5))
        XCTAssertTrue(app.item("filter-fluid").isSelected)
        app.item("history-month-picker").tap()
        XCTAssertTrue(app.item("history-month-picker-card").waitForExistence(timeout: 5))
    }

    /// With very large text the calendar scrolls away with the list.
    func testTheOpenTabGoesBackToTheTop() {
        for size in ["UICTContentSizeCategoryL", "UICTContentSizeCategoryAccessibilityXL"] {
            let app = launchDiary("demo", textSize: size)
            app.item("tab-history").tap()
            let title = app.item("history-day-title")
            XCTAssertTrue(title.waitForExistence(timeout: 5))
            let top = title.frame.minY
            app.item("history-scroll").swipeUp()
            app.item("tab-history").tap()
            Thread.sleep(forTimeInterval: 1.5)
            XCTAssertEqual(title.frame.minY, top, accuracy: 2, size)
        }
    }

    func testChangesTheLanguageAtOnce() {
        let app = launchDiary("demo")
        app.item("settings-button").tap()
        app.item("settings-row-language").tap()
        app.item("language-option-pt").tap()
        XCTAssertTrue(app.navigationBars["Definições"].waitForExistence(timeout: 5))
    }

    func testClearAllNeedsTheWord() {
        let app = launchDiary("demo")
        app.item("settings-button").tap()
        app.find("settings-row-clear-data").tap()
        app.alerts.textFields.firstMatch.typeText("NO")
        app.alerts.buttons["Delete"].tap()
        XCTAssertTrue(app.alerts.staticTexts["Type \"DELETE\" to confirm"].waitForExistence(timeout: 5))
        app.alerts.buttons.firstMatch.tap()
        app.find("settings-row-clear-data").tap()
        app.alerts.textFields.firstMatch.typeText("DELETE")
        app.alerts.buttons["Delete"].tap()
        app.navigationBars.buttons.firstMatch.tap()
        XCTAssertTrue(app.staticTexts["No entries yet today"].waitForExistence(timeout: 5))
    }

    func testADiaryThatCannotBeReadIsNotReplacedWithoutAsking() {
        let app = launchDiary("failed")
        app.item("load-failed-start-new").tap()
        app.alerts.buttons["Cancel"].tap()
        XCTAssertTrue(app.item("load-failed-retry").exists)
        app.item("load-failed-start-new").tap()
        app.alerts.buttons["Start a New Diary"].tap()
        XCTAssertTrue(app.item("onboarding-title-0").waitForExistence(timeout: 5))
    }

    func testTellsThatSavingFailed() {
        let app = launchDiary("empty", ["DIARY_SAVE_FAILS": "1"])
        app.openForm("leak")
        app.item("form-save").tap()
        XCTAssertTrue(app.alerts["Couldn't save your diary"].waitForExistence(timeout: 10))
    }

    func testSetsATargetOnceForManyTaps() {
        let app = launchDiary("empty")
        app.buttons["Set a target"].firstMatch.tap()
        app.item("goals-set-target").tap()
        app.buttons["Increase by 250 ml"].tap()
        app.buttons["Increase by 250 ml"].tap()
        // By its title: from the middle a swipe can press a button instead
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.2))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.95)))
        XCTAssertTrue(app.buttons["Edit Fluid Target"].waitForExistence(timeout: 5))
        app.buttons["Edit Fluid Target"].firstMatch.tap()
        app.item("goals-history").tap()
        XCTAssertEqual(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'fluid target changed'")).count, 1)
    }

    /// The system's own checks: clipped text, small targets, and missing labels
    /// and traits. Its checks of contrast and text size report the system's own
    /// bars; Theme.swift says the contrast of the colours.
    func testAccessibilityAudit() throws {
        let app = launchDiary("demo")
        try audit(app)
        app.item("tab-history").tap()
        try audit(app)
        app.item("settings-button").tap()
        try audit(app)
        app.navigationBars.buttons.firstMatch.tap()
        app.openForm("urination")
        try audit(app)
    }

    private func audit(_ app: XCUIApplication) throws {
        try app.performAccessibilityAudit(for: [.sufficientElementDescription, .hitRegion, .trait, .textClipped]) { issue in
            // The system does not make the title of a navigation bar larger: a
            // long press shows it large
            guard let element = issue.element else { return true }
            return issue.auditType == .textClipped && app.navigationBars.staticTexts[element.label].exists
        }
    }
}
