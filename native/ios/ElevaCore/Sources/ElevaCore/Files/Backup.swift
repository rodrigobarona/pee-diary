import Foundation

/// The backup file, which the iPhone and Android apps can both read.
public struct Backup: Sendable {
    /// The version this app writes and the newest it reads.
    public static let version = 1

    public enum ReadError: Error, Equatable {
        case incompatibleVersion, invalidFormat
    }

    /// Each entry once, in the file's order.
    public let entries: [DiaryEntry]
    /// Damaged or repeated entries that were left out.
    public let skippedEntries: Int
    // Nil when the file does not say: the current value then stays
    public let goals: DailyGoals?
    public let goalHistory: [GoalChange]?
    public let language: AppLanguage?

    /// Checks the whole file. One damaged entry is skipped and counted, so it
    /// cannot make every later backup unusable; any other wrong field rejects
    /// the file.
    public init(reading data: Data) throws(ReadError) {
        guard let file = try? JSONValue(parsing: data), file.objectValue != nil,
              let version = file["version"]?.numberValue.flatMap(Int.init(exactly:)), version >= 1
        else { throw .invalidFormat }
        guard version <= Self.version else { throw .incompatibleVersion }

        guard let list = file["entries"]?.arrayValue else { throw .invalidFormat }
        var ids = Set<String>()
        entries = list.compactMap(DiaryEntry.init(json:)).filter { ids.insert($0.id).inserted }
        skippedEntries = list.count - entries.count
        if entries.isEmpty, skippedEntries > 0 { throw .invalidFormat }

        if let value = file["goals"] {
            guard Self.isGoals(value) else { throw .invalidFormat }
            goals = DailyGoals(json: value)
        } else {
            goals = nil
        }
        if let value = file["goalHistory"] {
            guard let records = value.arrayValue, records.allSatisfy(Self.isGoalChange) else { throw .invalidFormat }
            goalHistory = records.compactMap(GoalChange.init(json:))
        } else {
            goalHistory = nil
        }
        if let value = file["language"] {
            guard let language = value.stringValue.flatMap(AppLanguage.init) else { throw .invalidFormat }
            self.language = language
        } else {
            language = nil
        }
        // The streak is worked out again, but a wrong one means a wrong file
        if let value = file["streak"] {
            guard let count = value["currentStreak"]?.numberValue.flatMap(Int.init(exactly:)), count >= 0,
                  let day = value["lastActiveDate"], day == .null || day.stringValue != nil
            else { throw .invalidFormat }
        }
        if let value = file["exportedAt"], value.stringValue == nil { throw .invalidFormat }
    }

    /// The diary after importing this backup over `current`.
    public func replacing(_ current: DiaryData) -> DiaryData {
        var data = current
        data.entries = entries
        if let goals { data.settings.goals = goals }
        if let goalHistory { data.settings.goalHistory = goalHistory }
        if let language { data.settings.language = language }
        return data
    }

    /// A backup file of the diary.
    public static func file(of diary: DiaryData, now: Date, calendar: Calendar) throws -> Data {
        let streak = Streak(dates: diary.entries.map(\.date), now: now, calendar: calendar)
        return try JSONValue.object([
            "version": .number(Double(version)),
            // Only entries a restore can read back
            "entries": .array(diary.entries.filter(\.isValid).map(\.json)),
            "goals": diary.settings.goals.json,
            "goalHistory": .array(diary.settings.goalHistory.map(\.json)),
            "language": .string(diary.settings.language.rawValue),
            "streak": .object([
                "currentStreak": .number(Double(streak.currentStreak)),
                "lastActiveDate": streak.lastActiveDay.map { .string($0.key) } ?? .null,
            ]),
            "exportedAt": .string(Timestamp(now).text),
        ]).data(pretty: true)
    }

    private static func isGoals(_ value: JSONValue) -> Bool {
        guard let target = value["fluidTarget"] else { return false }
        if let visits = value["voidTarget"], visits.numberValue == nil { return false }
        return target == .null || target.numberValue.map { $0 > 0 } == true
    }

    private static func isGoalChange(_ value: JSONValue) -> Bool {
        func isAmount(_ value: JSONValue?) -> Bool { value.map { $0 == .null || $0.numberValue != nil } ?? false }
        guard value["changedAt"]?.stringValue.flatMap(Timestamp.init) != nil,
              value["goals"].map(isGoals) == true, let changes = value["changes"], changes.objectValue != nil
        else { return false }
        return ["fluidTarget", "voidTarget"].allSatisfy { key in
            changes[key].map { isAmount($0["from"]) && isAmount($0["to"]) } ?? true
        }
    }
}
