import Foundation

/// Dates, times and numbers in words. The language is the app's; the clock,
/// the time zone and the first day of the week are the phone's.
public struct Formats: Sendable {
    public let language: AppLanguage
    /// Portuguese and Spanish as written in Europe; English as written in the
    /// phone's region (29 March or March 29).
    public let locale: Locale
    public let uses24HourClock: Bool
    public let calendar: Calendar

    public init(language: AppLanguage, region: String?, uses24HourClock: Bool, calendar: Calendar) {
        let identifier = switch language {
        case .es: "es-ES"
        case .pt: "pt-PT"
        case .en: region.map { "en-\($0)" } ?? "en"
        }
        var components = Locale.Components(identifier: identifier)
        components.hourCycle = uses24HourClock ? .zeroToTwentyThree : .oneToTwelve
        locale = Locale(components: components)
        self.language = language
        self.uses24HourClock = uses24HourClock
        var calendar = calendar.gregorian
        calendar.locale = locale
        self.calendar = calendar
    }

    /// The phone's settings now. They can change while the app runs.
    public static func device(_ language: AppLanguage) -> Formats {
        let device = Locale.autoupdatingCurrent
        let is24Hour = [.zeroToTwentyThree, .oneToTwentyFour].contains(device.hourCycle)
        var calendar = Calendar.current
        calendar.firstWeekday = device.firstDayOfWeek.calendarIndex
        return Formats(language: language, region: device.region?.identifier, uses24HourClock: is24Hour, calendar: calendar)
    }

    // MARK: Numbers

    /// 1504 is "1,504" in English and "1504" in Portuguese and Spanish, which
    /// group only from five digits.
    public func number(_ value: Double) -> String {
        let groups = language == .en || abs(value) >= 10_000
        return value.formatted(
            .number.locale(locale).precision(.fractionLength(0...3)).grouping(groups ? .automatic : .never)
        )
    }
    public func number(_ value: Int) -> String { number(Double(value)) }

    // MARK: Times

    /// "14:05" or "2:05 PM".
    public func time(_ date: Date) -> String {
        if uses24HourClock {
            let parts = calendar.dateComponents([.hour, .minute], from: date)
            return ClockTime(hour: parts.hour!, minute: parts.minute!).text
        }
        return date.formatted(style.hour().minute())
    }

    /// "14:00–17:00" or "2 PM–5 PM". 24 is midnight at the end of the day.
    public func hours(from start: Int, to end: Int) -> String { "\(hour(start))–\(hour(end))" }

    public func hour(_ hour: Int) -> String {
        if uses24HourClock { return ClockTime(hour: hour % 24, minute: 0).text }
        // A fixed day, away from any clock change
        let date = calendar.date(from: DateComponents(year: 2023, month: 1, day: 1, hour: hour % 24))!
        return date.formatted(style.hour())
    }

    // MARK: Dates

    /// "Monday, 28 December 2026"
    public func fullDate(_ date: Date) -> String {
        date.formatted(style.weekday(.wide).day().month(.wide).year())
    }
    /// "Monday, 28 December"
    public func weekdayAndDay(_ date: Date) -> String { date.formatted(style.weekday(.wide).day().month(.wide)) }
    /// "28 Dec"
    public func shortDay(_ date: Date) -> String { date.formatted(style.day().month(.abbreviated)) }
    /// "28 Dec 2026"
    public func mediumDate(_ date: Date) -> String { date.formatted(style.day().month(.abbreviated).year()) }
    /// "December 2026"
    public func monthAndYear(_ date: Date) -> String { date.formatted(style.month(.wide).year()) }
    /// "Dec"
    public func month(_ date: Date) -> String { date.formatted(style.month(.abbreviated)) }
    /// "Monday"
    public func weekday(_ date: Date) -> String { date.formatted(style.weekday(.wide)) }
    /// "M"
    public func weekdayLetter(_ date: Date) -> String { date.formatted(style.weekday(.narrow)) }

    /// The label under a chart bar. One letter, but three in Portuguese,
    /// where S is Monday, Friday and Saturday.
    public func chartWeekday(_ date: Date) -> String {
        guard language == .pt else { return weekdayLetter(date) }
        let short = date.formatted(style.weekday(.abbreviated)).prefix(3)
        return short.prefix(1).uppercased(with: locale) + short.dropFirst()
    }

    /// Any date of each weekday, starting on the phone's first day.
    public var weekdays: [Date] {
        // 1 January 2023 was a Sunday
        (0..<7).map { offset in
            let day = 1 + (calendar.firstWeekday - 1 + offset) % 7
            return calendar.date(from: DateComponents(year: 2023, month: 1, day: day, hour: 12))!
        }
    }

    private var style: Date.FormatStyle {
        Date.FormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone)
    }
}

extension Double {
    /// The shortest way to write the number, as the diary files do: "250",
    /// "330.5". Never grouped, always with a point.
    public var plainText: String {
        self == rounded() && abs(self) < 1e15 ? String(Int64(self)) : String(self)
    }
}

extension Locale.Weekday {
    var calendarIndex: Int {
        switch self {
        case .sunday: 1
        case .monday: 2
        case .tuesday: 3
        case .wednesday: 4
        case .thursday: 5
        case .friday: 6
        case .saturday: 7
        @unknown default: 2
        }
    }
}
