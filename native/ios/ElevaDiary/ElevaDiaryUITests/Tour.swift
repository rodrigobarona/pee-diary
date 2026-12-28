import XCTest

/// Pictures of every screen, for reviews and for the store. Not part of the
/// normal tests: run it with TOUR=en, or TOUR=pt,es:AccessibilityXXXL, in the
/// environment (TEST_RUNNER_TOUR on the command line).
@MainActor
final class Tour: XCTestCase {
    func testTour() throws {
        guard let tour = ProcessInfo.processInfo.environment["TOUR"] else { throw XCTSkip("Only on request") }
        for stop in tour.split(separator: ",") {
            let parts = stop.split(separator: ":").map(String.init)
            visit(language: parts[0], textSize: parts.count > 1 ? "UICTContentSizeCategory\(parts[1])" : nil, name: String(stop))
        }
    }

    private func visit(language: String, textSize: String?, name: String) {
        var number = 0
        func picture(_ screen: String) {
            Thread.sleep(forTimeInterval: 1.5)
            number += 1
            let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            attachment.name = "\(name)-\(number < 10 ? "0" : "")\(number)-\(screen)".replacing(":", with: "-")
            attachment.lifetime = .keepAlways
            add(attachment)
        }
        func open(_ kind: String, _ options: [String: String] = [:]) -> XCUIApplication {
            launchDiary(kind, options.merging(["DIARY_LANGUAGE": language]) { $1 }, textSize: textSize)
        }

        var app = open("new")
        for page in ["welcome", "track"] {
            picture(page)
            app.item("onboarding-next").tap()
        }
        picture("share")
        if app.item("onboarding-more").exists {
            app.item("onboarding-more").tap()
            picture("share-2")
        }

        app = open("empty")
        picture("today-empty")
        app.item("tab-history").tap()
        picture("history-empty")

        app = open("demo")
        for part in 1...4 {
            picture("today-\(part)")
            app.item("today-scroll").swipeUp(velocity: .slow)
        }
        app.item("tab-today").tap()
        app.item("today-total-fluid").tap()
        picture("today-choice")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.08)).tap()
        app.item("tab-history").tap()
        if app.item("tab-history").isHittable { app.item("tab-history").tap() }
        let yesterday = Calendar.current.date(byAdding: .day, value: -1, to: .now)!
        let key = yesterday.formatted(Date.ISO8601FormatStyle(timeZone: .current).year().month().day())
        let day = app.item("history-day-\(key)")
        // Yesterday is in the week before when today is its first day
        if !app.frame.contains(day.frame) { app.item("history-week-strip").swipeRight() }
        day.tap()
        picture("history")
        app.item("history-month-picker").tap()
        picture("history-month")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.97)).tap()
        for _ in 0..<4 where !app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'entry-'")).firstMatch.isHittable {
            app.item("history-scroll").swipeUp(velocity: .slow)
        }
        app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'entry-'")).firstMatch.tap()
        picture("edit-1")
        if app.item("form-cancel").exists {
            app.swipeUp()
            app.swipeUp()
            picture("edit-2")
            app.item("form-cancel").tap()
        }

        app.item("add-entry-button").tap()
        picture("add-menu")
        app.item("add-menu-fluid").tap()
        _ = app.item("form-cancel").waitForExistence(timeout: 10)
        picture("add-drink")
        app.item("form-cancel").tap()
        for type in ["urination", "leak"] {
            app.item("add-entry-button").tap()
            _ = app.item("add-menu-\(type)").waitForExistence(timeout: 10)
            app.item("add-menu-\(type)").tap()
            _ = app.item("form-cancel").waitForExistence(timeout: 10)
            picture("add-\(type)-1")
            app.swipeUp()
            picture("add-\(type)-2")
            app.item("form-cancel").tap()
        }

        app.item("settings-button").tap()
        for part in 1...3 {
            picture("settings-\(part)")
            app.item("settings-scroll").swipeUp()
        }
        for _ in 0..<4 { app.item("settings-scroll").swipeDown(velocity: .fast) }
        app.find("settings-row-goals").tap()
        picture("goals")
        app.swipeDown(velocity: .fast)
        app.find("settings-row-language").tap()
        picture("language")
        app.item("language-option-\(language)").tap()
        app.find("settings-row-export").tap()
        picture("export-1")
        app.swipeUp()
        picture("export-2")

        app = open("empty", ["DIARY_TERMS": "2020-01-01"])
        picture("terms")
        app = open("failed")
        picture("load-failed")
    }
}
