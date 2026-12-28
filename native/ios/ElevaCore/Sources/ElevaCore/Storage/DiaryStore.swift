import Foundation
import Observation

/// The diary the screens show and change.
@MainActor
@Observable
public final class DiaryStore {
    public enum State: Sendable {
        case ready
        /// The saved diary could not be read. Nothing is saved until it can,
        /// so the diary on the phone is not overwritten by an empty one.
        case failed
    }

    public private(set) var state = State.failed
    /// Until the diary is read, the first launch's: a message that it cannot
    /// be read is then in the phone's language.
    public private(set) var data = DiaryData(settings: .atFirstLaunch)
    public private(set) var streak = Streak()
    public private(set) var today: Day
    /// The entries of each local day, in the order they were added.
    public private(set) var entriesByDay: [Day: [DiaryEntry]] = [:]
    /// Whether a save failed since the user was last told.
    public var saveFailed = false
    /// Entries that could not be read at launch and were set aside, until the
    /// user was told.
    public var damagedEntries = 0

    public var entries: [DiaryEntry] { data.entries }
    public var settings: DiarySettings { data.settings }
    public var calendar: Calendar { environment.calendar() }

    /// The clock and calendar, replaced in tests.
    public struct Environment {
        public var now: @MainActor () -> Date
        public var calendar: @MainActor () -> Calendar
        public init(
            now: @escaping @MainActor () -> Date = { .now },
            calendar: @escaping @MainActor () -> Calendar = { .current }
        ) {
            self.now = now
            self.calendar = calendar
        }
    }

    @ObservationIgnored private let storage: any DiaryStorage
    @ObservationIgnored private let exports: ExportFolder
    @ObservationIgnored private let environment: Environment
    /// After a failed save the next one writes everything, so a change is
    /// not missing from the saved diary for good.
    @ObservationIgnored private var mustSaveAll = false
    /// The same for a failed Clear All Data. Only saving over it would leave
    /// the text of the old entries in the files.
    @ObservationIgnored private var mustErase = false

    public init(storage: any DiaryStorage, exports: ExportFolder = ExportFolder(), environment: Environment = Environment()) {
        self.storage = storage
        self.exports = exports
        self.environment = environment
        today = Day(environment.now(), in: environment.calendar())
        // Files of an earlier export may still be there
        try? exports.deleteAll()
        load()
    }

    // MARK: Reading

    /// Reads the saved diary, at launch and from Try Again.
    public func load() {
        do {
            if let saved = try storage.load() {
                data = saved.data
                damagedEntries = saved.damagedEntries
                state = .ready
            } else {
                // The first launch: a new diary in the phone's language
                data = DiaryData(settings: .atFirstLaunch)
                state = .ready
                save([.settings(data.settings)])
            }
        } catch {
            state = .failed
        }
        refresh()
    }

    /// Start a New Diary, after a failure: what cannot be read is kept in a
    /// recovery copy. Throws, with nothing changed, if it cannot be.
    public func startNewDiary() throws {
        guard state == .failed else { return }
        try storage.moveToRecovery()
        load()
    }

    /// Works out again what depends on the date and the time zone. Called
    /// after each change, at midnight and when the app comes back.
    public func refresh() {
        let calendar = calendar
        today = Day(environment.now(), in: calendar)
        entriesByDay = data.entries.grouped(in: calendar)
        streak = Streak(dates: data.entries.map(\.date), now: environment.now(), calendar: calendar)
    }

    public func entry(_ id: DiaryEntry.ID) -> DiaryEntry? { data.entries.first { $0.id == id } }

    public func fluidTarget(on day: Day) -> Double? {
        settings.goalHistory.fluidTarget(on: day, current: settings.goals.fluidTarget, calendar: calendar)
    }

    // MARK: Entries

    /// False when a value is not allowed: the entry is then not added.
    @discardableResult
    public func add(_ details: DiaryEntry.Details, at date: Date, notes: String? = nil) -> Bool {
        let entry = DiaryEntry(
            id: UUID().uuidString.lowercased(), timestamp: Timestamp(date), createdAt: Timestamp(environment.now()),
            notes: notes, details: details
        )
        guard state == .ready, entry.isValid else { return false }
        data.entries.append(entry)
        save([.save(entry)])
        return true
    }

    /// False when a value is not allowed: the entry then stays as it was.
    @discardableResult
    public func update(_ id: DiaryEntry.ID, _ change: (inout DiaryEntry) -> Void) -> Bool {
        guard state == .ready, let index = data.entries.firstIndex(where: { $0.id == id }),
              let updated = data.entries[index].edited(at: environment.now(), change)
        else { return false }
        if updated != data.entries[index] {
            data.entries[index] = updated
            save([.save(updated)])
        }
        return true
    }

    public func delete(_ id: DiaryEntry.ID) {
        guard state == .ready else { return }
        data.entries.removeAll { $0.id == id }
        save([.delete(id: id)])
    }

    // MARK: Settings

    public func updateSettings(_ change: (inout DiarySettings) -> Void) {
        guard state == .ready else { return }
        var settings = data.settings
        change(&settings)
        guard settings != data.settings else { return }
        data.settings = settings
        save([.settings(settings)])
    }

    /// Sets or, with nil, removes the target, and records the change.
    public func setFluidTarget(_ target: Double?) {
        let new = DailyGoals(json: DailyGoals(fluidTarget: target).json)
        let now = Timestamp(environment.now())
        updateSettings { settings in
            guard new != settings.goals else { return }
            settings.goalHistory.append(GoalChange(changedAt: now, from: settings.goals.fluidTarget, to: new.fluidTarget))
            settings.goals = new
        }
    }

    /// Records which Terms of Use were accepted, and when.
    public func acceptTerms() {
        let now = Timestamp(environment.now())
        updateSettings {
            $0.termsAcceptedVersion = Legal.termsVersion
            $0.termsAcceptedAt = now
        }
    }

    /// Get Started, on the last welcome page, also accepts the Terms.
    public func completeOnboarding() {
        acceptTerms()
        updateSettings { $0.hasCompletedOnboarding = true }
    }

    // MARK: Everything

    /// Clear All Data: entries, target and its history, reminders, recovery
    /// copies and exported files. Keeps the language, the finished welcome
    /// screens and the accepted terms.
    public func clearAll() {
        guard state == .ready else { return }
        var settings = DiarySettings()
        settings.language = data.settings.language
        settings.hasCompletedOnboarding = data.settings.hasCompletedOnboarding
        settings.termsAcceptedVersion = data.settings.termsAcceptedVersion
        settings.termsAcceptedAt = data.settings.termsAcceptedAt
        data = DiaryData(settings: settings)
        // Each on its own: one failure must not keep the other
        do {
            try storage.erase(keeping: settings)
            mustErase = false
            mustSaveAll = false
        } catch {
            mustErase = true
            saveFailed = true
        }
        do { try exports.deleteAll() } catch { saveFailed = true }
        refresh()
    }

    /// Replaces the diary with a backup's. All or nothing.
    public func importBackup(_ backup: Backup) throws {
        guard state == .ready else { throw CocoaError(.fileReadUnknown) }
        let imported = backup.replacing(data)
        try finishErasing()
        try storage.save([.replace(imported)])
        mustSaveAll = false
        data = imported
        refresh()
    }

    private func finishErasing() throws {
        guard mustErase else { return }
        try storage.erase(keeping: data.settings)
        mustErase = false
        mustSaveAll = true
    }

    private func save(_ changes: [DiaryChange]) {
        do {
            try finishErasing()
            try storage.save(mustSaveAll ? [.replace(data)] : changes)
            mustSaveAll = false
        } catch {
            mustSaveAll = true
            saveFailed = true
        }
        refresh()
    }
}
