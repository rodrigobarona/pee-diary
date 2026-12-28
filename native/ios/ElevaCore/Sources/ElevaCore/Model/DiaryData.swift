import Foundation

/// Everything the diary keeps on the phone.
public struct DiaryData: Hashable, Sendable {
    public var entries: [DiaryEntry] = []
    public var settings = DiarySettings()
    public init(entries: [DiaryEntry] = [], settings: DiarySettings = DiarySettings()) {
        self.entries = entries
        self.settings = settings
    }
}

/// Everything but the entries.
public struct DiarySettings: Hashable, Sendable {
    public var language = AppLanguage.en
    public var goals = DailyGoals()
    /// Oldest first.
    public var goalHistory: [GoalChange] = []
    public var opensAddMenuOnLaunch = true
    public var hasCompletedOnboarding = false
    public var termsAcceptedVersion: String?
    public var termsAcceptedAt: Timestamp?
    public var reminders = ReminderSettings()
    public init() {}

    /// Of a new diary: in the phone's language.
    static var atFirstLaunch: DiarySettings {
        var settings = DiarySettings()
        settings.language = .preferred()
        return settings
    }
}

extension GoalChange {
    /// Reads a stored change. A record that only changed the visit target of
    /// earlier versions reads as nil: that target no longer exists.
    init?(json: JSONValue) {
        guard let changedAt = json["changedAt"]?.stringValue.flatMap(Timestamp.init),
              let change = json["changes"]?["fluidTarget"]
        else { return nil }
        self.init(changedAt: changedAt, from: change["from"]?.numberValue, to: DailyGoals(json: json["goals"]).fluidTarget)
    }

    /// `null` is written, never left out: the other apps refuse a file
    /// without these fields.
    var json: JSONValue {
        .object([
            "changedAt": .string(changedAt.text),
            "goals": DailyGoals(fluidTarget: to).json,
            "changes": .object([
                "fluidTarget": .object([
                    "from": from.map { .number($0) } ?? .null,
                    "to": to.map { .number($0) } ?? .null,
                ]),
            ]),
        ])
    }
}

extension DiarySettings {
    /// Reads stored settings, with the default for anything missing or wrong.
    public init(json: JSONValue, defaults: DiarySettings = DiarySettings()) {
        self = defaults
        if let value = json["language"]?.stringValue.flatMap(AppLanguage.init) { language = value }
        if let value = json["goals"] { goals = DailyGoals(json: value) }
        if let value = json["goalHistory"] { goalHistory = (value.arrayValue ?? []).compactMap(GoalChange.init(json:)) }
        if let value = json["openAddMenuOnLaunch"]?.boolValue { opensAddMenuOnLaunch = value }
        if let value = json["hasCompletedOnboarding"]?.boolValue { hasCompletedOnboarding = value }
        if let value = json["termsAcceptedVersion"]?.stringValue { termsAcceptedVersion = value }
        if let value = json["termsAcceptedAt"]?.stringValue { termsAcceptedAt = Timestamp(value) }
        if let value = json["reminderSettings"] { reminders = ReminderSettings(json: value) }
    }

    public var json: JSONValue {
        .object([
            "language": .string(language.rawValue),
            "goals": goals.json,
            "goalHistory": .array(goalHistory.map(\.json)),
            "openAddMenuOnLaunch": .bool(opensAddMenuOnLaunch),
            "hasCompletedOnboarding": .bool(hasCompletedOnboarding),
            "termsAcceptedVersion": termsAcceptedVersion.map { .string($0) } ?? .null,
            "termsAcceptedAt": termsAcceptedAt.map { .string($0.text) } ?? .null,
            "reminderSettings": reminders.json,
        ])
    }
}
