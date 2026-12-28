import Foundation

public enum AppLanguage: String, CaseIterable, Sendable, Identifiable {
    case en, es, pt
    public var id: String { rawValue }

    /// The first of the phone's languages that the app has, English otherwise.
    /// Every kind of Portuguese and Spanish counts.
    public static func preferred(from languages: [String] = Locale.preferredLanguages) -> AppLanguage {
        let code = languages.first.flatMap { Locale(identifier: $0).language.languageCode?.identifier }
        return code.flatMap(AppLanguage.init(rawValue:)) ?? .en
    }
}

/// The user's own daily fluid target in ml. None until they set one: a
/// suggested amount would read as advice.
public struct DailyGoals: Hashable, Sendable {
    public var fluidTarget: Double?
    public init(fluidTarget: Double? = nil) { self.fluidTarget = fluidTarget }

    /// Reads stored goals; anything that is not a positive amount is no target.
    public init(json: JSONValue?) {
        fluidTarget = json?["fluidTarget"]?.numberValue.flatMap { $0 > 0 && $0.isFinite ? $0 : nil }
    }
    public var json: JSONValue { .object(["fluidTarget": fluidTarget.map { .number($0) } ?? .null]) }
}

/// A change of the target: when, from what, to what.
public struct GoalChange: Hashable, Sendable {
    public var changedAt: Timestamp
    public var from: Double?
    public var to: Double?
    public init(changedAt: Timestamp, from: Double?, to: Double?) {
        self.changedAt = changedAt
        self.from = from
        self.to = to
    }
}

public struct ReminderSettings: Hashable, Sendable {
    /// The intervals Settings offers, in hours.
    public static let intervalOptions = [2, 3, 4, 6]

    public var enabled = false
    public var intervalHours = 3
    public var quietHoursEnabled = true
    public var quietHoursStart = ClockTime(hour: 22, minute: 0)
    public var quietHoursEnd = ClockTime(hour: 7, minute: 0)
    public init() {}
}

/// A time of day, written "22:00".
public struct ClockTime: Hashable, Sendable {
    public let hour: Int
    public let minute: Int
    public init(hour: Int, minute: Int) {
        self.hour = hour
        self.minute = minute
    }
    public init?(_ text: String) {
        let bytes = Array(text.utf8)
        guard bytes.count == 5, bytes[2] == UInt8(ascii: ":"),
              bytes.enumerated().allSatisfy({ $0.offset == 2 || (48...57).contains($0.element) })
        else { return nil }
        let hour = Int(bytes[0] - 48) * 10 + Int(bytes[1] - 48)
        let minute = Int(bytes[3] - 48) * 10 + Int(bytes[4] - 48)
        guard hour < 24, minute < 60 else { return nil }
        self.init(hour: hour, minute: minute)
    }
    public var text: String { "\(hour < 10 ? "0" : "")\(hour):\(minute < 10 ? "0" : "")\(minute)" }
    public var minutesAfterMidnight: Int { hour * 60 + minute }
}

extension ReminderSettings {
    /// Reads stored settings, with the default for anything missing or wrong.
    public init(json: JSONValue?) {
        self.init()
        if let value = json?["enabled"]?.boolValue { enabled = value }
        if let value = json?["intervalHours"]?.numberValue.flatMap(Int.init(exactly:)), (1...24).contains(value) {
            intervalHours = value
        }
        if let value = json?["quietHoursEnabled"]?.boolValue { quietHoursEnabled = value }
        if let value = json?["quietHoursStart"]?.stringValue.flatMap(ClockTime.init) { quietHoursStart = value }
        if let value = json?["quietHoursEnd"]?.stringValue.flatMap(ClockTime.init) { quietHoursEnd = value }
    }

    public var json: JSONValue {
        .object([
            "enabled": .bool(enabled),
            "intervalHours": .number(Double(intervalHours)),
            "quietHoursEnabled": .bool(quietHoursEnabled),
            "quietHoursStart": .string(quietHoursStart.text),
            "quietHoursEnd": .string(quietHoursEnd.text),
        ])
    }
}
