import Foundation

/// A calendar day where the user is, written "2026-12-28". The diary groups
/// entries by this day, never by the UTC date.
public struct Day: Hashable, Sendable, Comparable, Identifiable {
    public let year: Int
    public let month: Int
    public let day: Int
    public var id: String { key }

    public init(_ date: Date, in calendar: Calendar) {
        let parts = calendar.gregorian.dateComponents([.year, .month, .day], from: date)
        year = parts.year!
        month = parts.month!
        day = parts.day!
    }

    /// Nil unless the text is a real day written as yyyy-MM-dd.
    public init?(_ key: String) {
        guard key.utf8.count == 10, let noon = Timestamp("\(key)T12:00:00Z") else { return nil }
        self.init(noon.date, in: .utc)
    }

    public var key: String {
        func pad(_ value: Int) -> String { value < 10 ? "0\(value)" : "\(value)" }
        return "\(String(repeating: "0", count: max(0, 4 - "\(year)".count)))\(year)-\(pad(month))-\(pad(day))"
    }

    /// The first moment of the day. Where the clocks change at midnight this
    /// is not always 00:00.
    public func start(in calendar: Calendar) -> Date {
        let calendar = calendar.gregorian
        let noon = calendar.date(from: DateComponents(year: year, month: month, day: day, hour: 12))!
        return calendar.startOfDay(for: noon)
    }

    public func adding(days: Int) -> Day {
        let calendar = Calendar.utc
        let noon = calendar.date(from: DateComponents(year: year, month: month, day: day, hour: 12))!
        return Day(calendar.date(byAdding: .day, value: days, to: noon)!, in: calendar)
    }

    public static func < (left: Day, right: Day) -> Bool {
        (left.year, left.month, left.day) < (right.year, right.month, right.day)
    }
}

extension Calendar {
    static let utc: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .gmt
        return calendar
    }()

    /// The Gregorian calendar in this calendar's time zone. Phones set to
    /// another calendar (Buddhist, say) still count diary days the same way.
    var gregorian: Calendar {
        if identifier == .gregorian { return self }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        calendar.firstWeekday = firstWeekday
        return calendar
    }
}

extension Sequence where Element == DiaryEntry {
    /// The entries of each local day, in the order they came.
    public func grouped(in calendar: Calendar) -> [Day: [DiaryEntry]] {
        Dictionary(grouping: self) { Day($0.date, in: calendar) }
    }
}
