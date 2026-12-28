#if DEBUG
import ElevaCore
import Foundation

/// Made-up diaries for UI tests, screenshots and trying the app by hand. Set
/// DIARY in the scheme's environment, or pass "-DIARY demo" to the app: the
/// real diary is then not touched.
///
/// - `new`: the first launch
/// - `empty`: the welcome screens finished, nothing logged
/// - `demo`: two months of entries
/// - `failed`: a diary that cannot be read
/// - `damaged`: a demo diary with entries that could not be read
///
/// DIARY_LANGUAGE is en, es or pt. DIARY_OPENS_MENU=1 keeps "Open Add Menu on
/// Launch" on.
enum TestDiary {
    static var fromEnvironment: AppModel? {
        let arguments = UserDefaults.standard.volatileDomain(forName: UserDefaults.argumentDomain)
            .compactMapValues { $0 as? String }
        let environment = ProcessInfo.processInfo.environment.merging(arguments) { $1 }
        guard let kind = environment["DIARY"] else { return nil }
        let language = environment["DIARY_LANGUAGE"].flatMap(AppLanguage.init)
        let storage = TestStorage()
        var data = DiaryData()
        data.settings.language = language ?? .en
        data.settings.hasCompletedOnboarding = true
        data.settings.termsAcceptedVersion = environment["DIARY_TERMS"] ?? Legal.termsVersion
        data.settings.opensAddMenuOnLaunch = environment["DIARY_OPENS_MENU"] == "1"
        if kind == "demo" || kind == "damaged" {
            data.entries = demoEntries()
            let change = Date.now.addingTimeInterval(-40 * 86_400)
            data.settings.goals.fluidTarget = 1_500
            data.settings.goalHistory = [
                GoalChange(changedAt: Timestamp(change), from: nil, to: 1_250),
                GoalChange(changedAt: Timestamp(change.addingTimeInterval(20 * 86_400)), from: 1_250, to: 1_500),
            ]
        }
        if kind == "new" {
            data.settings.hasCompletedOnboarding = false
            data.settings.termsAcceptedVersion = nil
            data.settings.opensAddMenuOnLaunch = true
        }
        storage.saved = SavedDiary(data, damagedEntries: kind == "damaged" ? 2 : 0)
        storage.failsToLoad = kind == "failed"
        storage.failsToSave = environment["DIARY_SAVE_FAILS"] == "1"
        let exports = ExportFolder(.temporaryDirectory.appending(path: "TestExports"))
        return AppModel(store: DiaryStore(storage: storage, exports: exports), exports: exports)
    }

    /// The same every day, up to now: no random numbers.
    static func demoEntries(now: Date = .now, calendar: Calendar = .current, days: Int = 60) -> [DiaryEntry] {
        var entries: [DiaryEntry] = []
        func add(_ day: Int, _ hour: Int, _ minute: Int, _ details: DiaryEntry.Details, notes: String? = nil) {
            let start = Day(now, in: calendar).adding(days: -day).start(in: calendar)
            guard let date = calendar.date(bySettingHour: hour, minute: minute, second: 0, of: start), date <= now else { return }
            entries.append(DiaryEntry(
                id: "demo-\(day)-\(hour)-\(minute)", timestamp: Timestamp(date), createdAt: Timestamp(date), notes: notes, details: details
            ))
        }
        func visit(_ volume: VolumeSize, _ urgency: Int, leak: Bool = false, pain: Bool = false, ml: Double? = nil) -> DiaryEntry.Details {
            .urination(Urination(volume: volume, volumeMl: ml, urgency: Urgency(urgency)!, hadLeak: leak, hadPain: pain))
        }
        func drink(_ type: DrinkType, _ amount: Double) -> DiaryEntry.Details { .fluid(Fluid(drinkType: type, amount: amount)) }
        for day in (0..<days).reversed() where day % 13 != 12 {
            let shift = (day * 7) % 11
            if day % 3 == 0 { add(day, 2, 40 + shift, visit(.medium, 4)) }
            add(day, 7, 5 + shift, visit(.large, 3, ml: day % 4 == 0 ? 420 : nil))
            add(day, 7, 30 + shift, drink(.coffee, 200))
            add(day, 9, 50 + shift, visit(.small, 2 + day % 3))
            add(day, 10, 20 + shift, drink(.water, 500))
            add(day, 12, 45 + shift, visit(.medium, 3, leak: day % 9 == 4))
            add(day, 13, 10 + shift, drink(.water, day % 2 == 0 ? 500 : 250), notes: day % 5 == 0 ? "With lunch" : nil)
            if day % 6 == 1 {
                add(day, 15, 25 + shift, .leak(Leak(severity: .drops, urgency: Urgency(3)!, activity: .coughing)), notes: "At work")
            }
            add(day, 16, 15 + shift, drink(.tea, 250))
            add(day, 17, 40 + shift, visit(.medium, 4))
            add(day, 20, 5 + shift, drink(day % 7 == 2 ? .alcohol : .juice, 200))
            add(day, 22, 35 + shift, visit(.small, 2, pain: day % 11 == 3))
        }
        return entries
    }
}

/// Keeps the diary until the app closes.
final class TestStorage: DiaryStorage {
    var saved: SavedDiary?
    var failsToLoad = false
    var failsToSave = false

    func load() throws -> SavedDiary? {
        if failsToLoad { throw CocoaError(.fileReadCorruptFile) }
        return saved
    }
    func save(_ changes: [DiaryChange]) throws { if failsToSave { throw CocoaError(.fileWriteOutOfSpace) } }
    func moveToRecovery() throws {
        failsToLoad = false
        saved = nil
    }
    func erase(keeping settings: DiarySettings) throws {}
}
#endif
