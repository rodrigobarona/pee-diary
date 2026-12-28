import Foundation

/// A moment written as the diary files write it: ISO 8601 in UTC, with
/// seconds, such as "2026-12-28T07:10:00.000Z". Keeps the original text, so a
/// diary that is read and saved again does not change.
public struct Timestamp: Hashable, Sendable, Comparable {
    public let text: String
    public let date: Date

    /// Nil unless the text is a real UTC date and time ending in "Z".
    public init?(_ text: String) {
        guard let date = Self.parse(text) else { return nil }
        self.text = text
        self.date = date
    }

    /// The moment, to the millisecond.
    public init(_ date: Date) {
        let milliseconds = Int64((date.timeIntervalSince1970 * 1000).rounded(.down))
        self.date = Date(timeIntervalSince1970: Double(milliseconds) / 1000)
        self.text = Self.format(milliseconds)
    }

    public static func < (left: Timestamp, right: Timestamp) -> Bool { left.date < right.date }

    // DateFormatter accepts more shapes than the diary files allow, so the
    // text is checked by hand: YYYY-MM-DDTHH:MM:SS[.digits]Z
    private static func parse(_ text: String) -> Date? {
        let bytes = Array(text.utf8)
        guard bytes.count >= 20, bytes.last == UInt8(ascii: "Z") else { return nil }

        func number(_ range: Range<Int>) -> Int? {
            var value = 0
            for byte in bytes[range] {
                guard (UInt8(ascii: "0")...UInt8(ascii: "9")).contains(byte) else { return nil }
                value = value * 10 + Int(byte - UInt8(ascii: "0"))
            }
            return value
        }
        func has(_ character: Unicode.Scalar, at index: Int) -> Bool { bytes[index] == UInt8(ascii: character) }

        guard has("-", at: 4), has("-", at: 7), has("T", at: 10), has(":", at: 13), has(":", at: 16),
              let year = number(0..<4), let month = number(5..<7), let day = number(8..<10),
              let hour = number(11..<13), let minute = number(14..<16), let second = number(17..<19),
              (1...12).contains(month), (1...daysIn(month: month, year: year)).contains(day),
              hour < 24, minute < 60, second < 60
        else { return nil }

        var milliseconds = 0
        if bytes.count > 20 {
            let digits = 20..<(bytes.count - 1)
            guard has(".", at: 19), !digits.isEmpty, digits.allSatisfy({ number($0..<($0 + 1)) != nil }) else { return nil }
            for position in 0..<3 {
                let index = 20 + position
                milliseconds = milliseconds * 10 + (digits.contains(index) ? number(index..<(index + 1))! : 0)
            }
        }
        let seconds = daysSince1970(year, month, day) * 86_400 + hour * 3_600 + minute * 60 + second
        return Date(timeIntervalSince1970: Double(seconds * 1000 + milliseconds) / 1000)
    }

    private static func daysIn(month: Int, year: Int) -> Int {
        let isLeap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
        return [31, isLeap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31][month - 1]
    }

    // Days between 1 January 1970 and a Gregorian date (years start in March,
    // so the leap day is the last day of the year)
    private static func daysSince1970(_ year: Int, _ month: Int, _ day: Int) -> Int {
        let y = month <= 2 ? year - 1 : year
        let era = (y >= 0 ? y : y - 399) / 400
        let yearOfEra = y - era * 400
        let dayOfYear = (153 * (month + (month > 2 ? -3 : 9)) + 2) / 5 + day - 1
        return era * 146_097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719_468
    }

    private static func format(_ milliseconds: Int64) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .gmt
        let seconds = Int64((Double(milliseconds) / 1000).rounded(.down))
        let parts = calendar.dateComponents(
            [.year, .month, .day, .hour, .minute, .second],
            from: Date(timeIntervalSince1970: Double(seconds))
        )
        func pad(_ value: Int, _ width: Int = 2) -> String {
            let digits = String(value)
            return String(repeating: "0", count: max(0, width - digits.count)) + digits
        }
        return "\(pad(parts.year!, 4))-\(pad(parts.month!))-\(pad(parts.day!))"
            + "T\(pad(parts.hour!)):\(pad(parts.minute!)):\(pad(parts.second!))"
            + ".\(pad(Int(milliseconds - seconds * 1000), 3))Z"
    }
}
