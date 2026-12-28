import Foundation

/// How many days in a row have entries, ending today or yesterday.
public struct Streak: Hashable, Sendable {
    public var currentStreak: Int
    public var lastActiveDay: Day?

    public init(currentStreak: Int = 0, lastActiveDay: Day? = nil) {
        self.currentStreak = currentStreak
        self.lastActiveDay = lastActiveDay
    }

    public init(dates: some Sequence<Date>, now: Date, calendar: Calendar) {
        let days = Set(dates.map { Day($0, in: calendar) })
        let today = Day(now, in: calendar)
        let yesterday = today.adding(days: -1)
        guard let last = days.contains(today) ? today : days.contains(yesterday) ? yesterday : nil else {
            self.init(currentStreak: 0, lastActiveDay: days.max())
            return
        }
        var count = 0
        var day = last
        while days.contains(day) {
            count += 1
            day = day.adding(days: -1)
        }
        self.init(currentStreak: count, lastActiveDay: last)
    }
}

extension DiaryEntry {
    /// The entry with new values and a record of what changed. Nil when a
    /// new value is not allowed: the entry must then stay as it was.
    public func edited(at now: Date, _ change: (inout DiaryEntry) -> Void) -> DiaryEntry? {
        var updated = self
        change(&updated)
        updated.editHistory = editHistory
        let old = fields
        let new = updated.fields
        var changes: [String: EditRecord.Change] = [:]
        for key in Set(old.keys).union(new.keys) where old[key] != new[key] {
            changes[key] = EditRecord.Change(from: old[key], to: new[key])
        }
        if changes.isEmpty { return self }
        updated.editHistory = (editHistory ?? []) + [EditRecord(editedAt: Timestamp(now), changes: changes)]
        return updated.isValid ? updated : nil
    }
}

extension [GoalChange] {
    /// The target that applied on a day, changes made that day included.
    /// Before the first change it is that change's starting value; with no
    /// changes at all it is the current one.
    public func fluidTarget(on day: Day, current: Double?, calendar: Calendar) -> Double? {
        guard let first else { return current }
        let nextDay = day.adding(days: 1).start(in: calendar)
        // Up to the first later change, as the other apps do: the phone's
        // clock may have been set back between two changes
        return prefix { $0.changedAt.date < nextDay }.last.map(\.to) ?? first.from
    }
}

extension ReminderSettings {
    public struct Time: Hashable, Sendable {
        public let hour: Int
        /// The id of the repeating notification, "diary-reminder-0900".
        public var id: String { "diary-reminder-\(hour < 10 ? "0" : "")\(hour)00" }
    }

    /// The times of day reminders appear: every few hours from midnight,
    /// without the quiet hours. At most 24, well under iOS's limit of 64.
    public var times: [Time] {
        guard enabled else { return [] }
        return stride(from: 0, to: 24, by: intervalHours)
            .filter { !quietHoursEnabled || !isQuiet(minutesAfterMidnight: $0 * 60) }
            .map(Time.init)
    }

    // Quiet hours may run over midnight. The start is quiet, the end is not;
    // the same start and end mean no quiet hours.
    func isQuiet(minutesAfterMidnight minutes: Int) -> Bool {
        let start = quietHoursStart.minutesAfterMidnight
        let end = quietHoursEnd.minutesAfterMidnight
        return start > end ? minutes >= start || minutes < end : minutes >= start && minutes < end
    }
}

/// What the app shows first, once the diary has loaded. Only ever one thing.
public enum LaunchAction: String, Sendable {
    case onboarding, termsUpdate, addMenu, none

    public init(hasCompletedOnboarding: Bool, termsAcceptedVersion: String?, opensAddMenu: Bool, currentTerms: String = Legal.termsVersion) {
        if !hasCompletedOnboarding {
            self = .onboarding
        } else if termsAcceptedVersion != currentTerms {
            self = .termsUpdate
        } else {
            self = opensAddMenu ? .addMenu : .none
        }
    }
}

public enum Legal {
    /// Publication date of the Terms of Use the app asks people to accept.
    /// Change it whenever the published terms change.
    public static let termsVersion = "2026-11-11"

    public enum Page: String, Sendable {
        case privacy, terms
        case privacyChoices = "privacy-choices"
    }
    public static func url(_ page: Page, language: AppLanguage) -> URL {
        URL(string: "https://diary.eleva.care/\(language.rawValue)/\(page.rawValue)")!
    }
}
