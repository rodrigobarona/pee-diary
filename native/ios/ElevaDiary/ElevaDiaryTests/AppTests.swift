import ElevaCore
import Foundation
import Testing
import UIKit
import UserNotifications
@testable import ElevaDiary

@MainActor private final class Clock { var now = Date.now }

@MainActor private func makeApp(clock: Clock = Clock(), _ change: (inout DiaryData) -> Void = { _ in }) -> AppModel {
    var data = DiaryData()
    data.settings.hasCompletedOnboarding = true
    data.settings.termsAcceptedVersion = Legal.termsVersion
    change(&data)
    let storage = TestStorage()
    storage.saved = SavedDiary(data)
    let exports = ExportFolder(.temporaryDirectory.appending(path: "Tests-\(UUID().uuidString)"))
    return AppModel(
        store: DiaryStore(storage: storage, exports: exports, environment: .init(now: { clock.now })), exports: exports, reminders: ReminderScheduler(center: nil)
    )
}

@Suite @MainActor struct LaunchTests {
    @Test func opensTheAddMenuOnce() {
        let app = makeApp()
        app.launchIfNeeded()
        #expect(app.router.sheet == .addMenu)
        app.router.sheet = nil
        app.launchIfNeeded()
        #expect(app.router.sheet == nil)
    }

    @Test func newTermsComeBeforeTheAddMenu() {
        let app = makeApp { $0.settings.termsAcceptedVersion = "2020-01-01" }
        app.launchIfNeeded()
        #expect(app.router.sheet == .terms)
    }

    @Test func aMessageAboutDamagedEntriesComesFirst() {
        let app = makeApp()
        app.store.damagedEntries = 1
        app.launchIfNeeded()
        #expect(app.router.sheet == nil)
        app.store.damagedEntries = 0
        app.launchIfNeeded()
        #expect(app.router.sheet == .addMenu)
    }

    @Test func nothingOpensOverTheWelcomeScreens() {
        let app = makeApp { $0.settings.hasCompletedOnboarding = false }
        app.launchIfNeeded()
        #expect(app.router.sheet == nil)
        app.finishOnboarding()
        #expect(app.store.settings.hasCompletedOnboarding)
        #expect(app.store.settings.termsAcceptedVersion == Legal.termsVersion)
        #expect(app.router.sheet == nil)
    }
}

@Suite @MainActor struct RouterTests {
    @Test func theOpenTabGoesBackAndThenToTheTop() {
        let router = Router()
        router.openSettings()
        #expect(router.today == [.settings])
        router.select(.today)
        #expect(router.today.isEmpty)
        #expect(router.scrollsToTop == 0)
        router.select(.today)
        #expect(router.scrollsToTop == 1)
        router.select(.history)
        #expect(router.tab == .history)
        #expect(router.scrollsToTop == 1)
    }

    @Test func aSheetWaitsForTheOneBefore() {
        let router = Router()
        router.present(.addMenu)
        #expect(router.sheet == .addMenu)
        router.sheetAppeared()
        router.present(.add(.fluid))
        #expect(router.sheet == nil)
        #expect(router.isSheetVisible)
        router.sheetWasDismissed()
        #expect(router.sheet == .add(.fluid))
        router.sheetAppeared()
        // A tap on "+" while the form still slides away
        router.sheet = nil
        router.present(.addMenu)
        #expect(router.sheet == nil)
        router.sheetWasDismissed()
        #expect(router.sheet == .addMenu)
        router.sheetAppeared()
        router.sheet = nil
        router.sheetWasDismissed()
        #expect(!router.isSheetVisible)
    }

    /// Two rows tapped with two fingers: SwiftUI has not shown the first yet,
    /// so it will never say that it was dismissed.
    @Test func twoSheetsAtOnceDoNotLockTheApp() {
        let router = Router()
        router.present(.goals)
        router.present(.export)
        #expect(router.sheet == .export)
        router.sheet = nil
        #expect(!router.isSheetVisible)
        router.present(.addMenu)
        #expect(router.sheet == .addMenu)
    }

    @Test func historyFollowsTheNewDayOnlyFromTheOldOne() {
        let clock = Clock()
        let app = makeApp(clock: clock)
        let today = app.store.today
        clock.now.addTimeInterval(86_400)
        app.refresh()
        #expect(app.history.day == today.adding(days: 1))
        app.history.day = today.adding(days: -5)
        clock.now.addTimeInterval(86_400)
        app.refresh()
        #expect(app.history.day == today.adding(days: -5))
    }

    @Test func todayOpensHistoryWhereItWasTapped() {
        let app = makeApp()
        let day = app.store.today.adding(days: -3)
        app.history.entry = "old"
        // Beside a wide window the other tab can still have Settings open
        app.router.history = [.settings]
        app.showHistory(day, period: .evening)
        #expect(app.router.tab == .history)
        #expect(app.router.history.isEmpty)
        #expect(app.history.day == day)
        #expect(app.history.expanded == [.evening])
        #expect(app.history.entry == nil)
        app.showHistory(app.store.today, filter: .leak)
        #expect(app.history.filter == .leak)
        #expect(app.history.expanded == Set(TimePeriod.allCases))
    }
}

@Suite @MainActor struct ActionTests {
    @Test func clearAllForgetsWhatHistoryShowed() {
        let app = makeApp {
            $0.entries = TestDiary.demoEntries()
            $0.settings.language = .pt
            $0.settings.goals.fluidTarget = 2_000
        }
        app.showHistory(app.store.today.adding(days: -9), filter: .leak)
        app.clearAll()
        #expect(app.store.entries.isEmpty)
        #expect(app.store.settings.goals.fluidTarget == nil)
        #expect(app.language == .pt)
        #expect(app.history.day == app.store.today)
        #expect(app.history.filter == nil)
    }

    /// A backup file can have any number. The screens must survive it.
    @Test func hugeAmountsDoNotStopTheApp() {
        #expect(1e19.count == 1_000_000_000)
        #expect(1.4.count == 1)
        #expect((-3.0).count == 0)
        let entry = DiaryEntry(id: "a", timestamp: Timestamp(.now), createdAt: nil, notes: nil, details: .fluid(Fluid(drinkType: .tea, amount: 1e19)))
        var draft = EntryDraft(entry)
        draft.changeAmount(by: 50)
        let app = makeApp { $0.entries = [entry] }
        #expect(!app.spokenTotals(DayTotals(app.store.today, entries: [entry], calendar: app.store.calendar)).isEmpty)
    }

    @Test func aTargetStartsFromWhatTheUserDrinks() {
        let calendar = Calendar(identifier: .gregorian)
        let today = Day(.now, in: calendar)
        func day(_ amount: Double, _ offset: Int) -> DayTotals {
            var totals = DayTotals(today.adding(days: -offset), entries: [], calendar: calendar)
            totals.fluids = amount
            return totals
        }
        #expect(GoalsSheet.start(for: []) == 1_500)
        #expect(GoalsSheet.start(for: [day(0, 1), day(1_900, 2), day(1_700, 3)]) == 1_750)
        #expect(GoalsSheet.start(for: [day(100, 1)]) == 500)
        #expect(GoalsSheet.start(for: [day(20_000, 1)]) == 5_000)
    }

    @Test func remindersKeepTheQuietHoursAndSayNothingPrivate() throws {
        var settings = ReminderSettings()
        #expect(ReminderScheduler.requests(for: settings, texts: Texts(.en)).isEmpty)
        settings.enabled = true
        settings.intervalHours = 3
        let requests = ReminderScheduler.requests(for: settings, texts: Texts(.pt))
        #expect(!requests.isEmpty)
        for request in requests {
            let trigger = try #require(request.trigger as? UNCalendarNotificationTrigger)
            let hour = try #require(trigger.dateComponents.hour)
            #expect((7..<22).contains(hour))
            #expect(trigger.repeats)
            #expect(request.content.title == Texts(.pt)("settings.reminderNotificationTitle"))
        }
        #expect(Set(requests.map(\.identifier)).count == requests.count)
    }

    @Test func exportsEachFormat() async throws {
        let app = makeApp { $0.entries = TestDiary.demoEntries(days: 5) }
        let range = DayRange(.allTime, entries: app.store.entries, now: .now, calendar: app.store.calendar)
        for format in ExportFormat.allCases {
            let url = try await format.file(
                of: app.store.entries, range: range, texts: app.texts, formats: app.formats, in: app.exports
            )
            #expect(url.pathExtension == format.rawValue)
            #expect(try Data(contentsOf: url).count > 100)
        }
        try app.exports.deleteAll()
    }
}

/// What the compiler cannot see: names of texts and symbols.
@Suite @MainActor struct ResourceTests {
    private static var sources: String {
        get throws {
            let folder = URL(filePath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "ElevaDiary")
            let files = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: nil)!
            return try files.compactMap { $0 as? URL }.filter { $0.pathExtension == "swift" }
                .map { try String(contentsOf: $0, encoding: .utf8) }.joined(separator: "\n")
        }
    }

    @Test func everyTextExistsInEveryLanguage() throws {
        let sources = try Self.sources
        // Whole keys only: "history.today", not "fluid.\(type)"
        let keys = sources.matches(of: /"((?:[a-z0-9]+[A-Za-z0-9]*\.)+[A-Za-z0-9]+)"/).map { String($0.1) }
        let groups = Set(Texts(.en).keys.compactMap { $0.split(separator: ".").first.map(String.init) })
        // Symbols also have dots in their names
        let used = Set(keys).filter { groups.contains(String($0.split(separator: ".")[0])) && UIImage(systemName: $0) == nil }
        #expect(used.count > 150)
        for language in AppLanguage.allCases {
            let known = Texts(language).keys
            for key in used {
                #expect(known.contains(key) || known.contains("\(key).other"), "\(key) in \(language)")
            }
        }
    }

    @Test func everyTextWithAValueInItsNameExists() {
        let keys = Texts(.en).keys
        let names = EntryType.allCases.flatMap { ["entry.\($0)", "add.\($0)", "add.\($0)Desc", $0.editTitleKey, $0.addTitleKey] }
            + DrinkType.allCases.map { "fluid.\($0)" } + LeakActivity.allCases.map { "leak.activities.\($0)" }
            + LeakSeverity.allCases.flatMap { ["leak.\($0)", "leak.\($0)Desc"] } + VolumeSize.allCases.map(\.textKey)
            + TimePeriod.allCases.map { "timePeriod.\($0)" } + Urgency.allCases.map { "urgency.\($0.level)" }
            + ExportFormat.allCases.flatMap { ["export.\($0)", "export.\($0)Desc"] }
            + SummaryPeriod.allCases.map { "insights.\($0)" }
            + OnboardingView.Page.allCases.flatMap { page in ["title", "subtitle", "description"].map { "onboarding.\(page).\($0)" } }
        for name in names { #expect(keys.contains(name), "\(name)") }
    }

    @Test func everySymbolExists() throws {
        var names = EntryType.allCases.map(\.symbol) + DrinkType.allCases.map(\.symbol) + LeakSeverity.allCases.map(\.symbol)
            + LeakActivity.allCases.map(\.symbol) + TimePeriod.allCases.map(\.symbol) + ExportFormat.allCases.map(\.symbol)
            + OnboardingView.Page.allCases.flatMap { [$0.symbols.main, $0.symbols.left, $0.symbols.right] }
        names += try Self.sources.matches(of: /(?:systemName|symbol|systemImage): "([a-z0-9.]+)"/).map { String($0.1) }
        // The rows of Settings: row("terms", "doc.text.fill", …
        names += try Self.sources.matches(of: /(?:row|toggle|link)\(\s*"[a-z-]+", "([a-z0-9.]+)"/).map { String($0.1) }
        #expect(names.count > 70)
        for name in names { #expect(UIImage(systemName: name) != nil, "\(name)") }
    }
}
