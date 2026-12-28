import Foundation

/// The totals of one day, for Today and the Summary charts.
public struct DayTotals: Hashable, Sendable, Identifiable {
    /// Volumes used to estimate output when no exact amount was entered.
    public static let estimatedVolume: [VolumeSize: Double] = [.small: 100, .medium: 250, .large: 400]
    /// Bathroom visits from this hour to the next one count as night visits.
    public static let nightHours = (start: 21, end: 5)

    public let day: Day
    public var visits = 0
    public var fluids = 0.0
    public var leaks = 0
    /// ml, exact where the user measured and estimated elsewhere.
    public var output = 0.0
    public var nightVisits = 0
    public var id: Day { day }

    public init(_ day: Day, entries: [DiaryEntry], calendar: Calendar) {
        self.day = day
        for entry in entries {
            switch entry.details {
            case .fluid(let fluid): fluids += fluid.amount
            case .leak: leaks += 1
            case .urination(let visit):
                visits += 1
                output += visit.volumeMl ?? Self.estimatedVolume[visit.volume]!
                let hour = calendar.component(.hour, from: entry.date)
                if hour >= Self.nightHours.start || hour < Self.nightHours.end { nightVisits += 1 }
            }
        }
    }

    /// Days with only a leak do not count in the averages.
    var countsInAverages: Bool { visits > 0 || fluids > 0 }

    /// Some days in a row, ending with `last`.
    public static func days(
        _ count: Int, endingOn last: Day, entries: [Day: [DiaryEntry]], calendar: Calendar
    ) -> [DayTotals] {
        (0..<count).map { offset in
            let day = last.adding(days: offset - count + 1)
            return DayTotals(day, entries: entries[day] ?? [], calendar: calendar)
        }
    }
}

public enum Trend: String, Sendable { case up, down, stable }

/// The Summary's cards for a period, compared with the one before it.
public struct PeriodStats: Hashable, Sendable {
    public struct Comparison: Hashable, Sendable {
        public var visits: Trend
        public var fluids: Trend
        public var visitsDifference: Double
        public var fluidsDifference: Double
    }

    public var averageVisits: Double
    public var averageFluids: Double
    /// Days that reached the target that applied that day, out of `days`.
    public var daysOnTarget: Int
    /// Days with a bathroom visit or a drink.
    public var days: Int
    public var nightVisits: Int
    public var averageNightVisits: Double
    /// Nil when the period before has no data to compare with.
    public var comparison: Comparison?

    public init(_ current: [DayTotals], previous: [DayTotals], target: (Day) -> Double?) {
        let count = current.count(where: \.countsInAverages)
        let visits = Self.average(current.map { Double($0.visits) }, over: count)
        let fluids = Self.average(current.map(\.fluids), over: count)
        averageVisits = Self.oneDecimal(visits)
        averageFluids = Self.rounded(fluids)
        days = count
        daysOnTarget = current.count { day in target(day.day).map { day.fluids >= $0 } ?? false }
        nightVisits = current.map(\.nightVisits).reduce(0, +)
        averageNightVisits = Self.oneDecimal(Self.average([Double(nightVisits)], over: count))

        let previousCount = previous.count(where: \.countsInAverages)
        if previousCount > 0 {
            let previousVisits = Self.average(previous.map { Double($0.visits) }, over: previousCount)
            let previousFluids = Self.average(previous.map(\.fluids), over: previousCount)
            comparison = Comparison(
                visits: Self.trend(visits, previousVisits),
                fluids: Self.trend(fluids, previousFluids),
                visitsDifference: abs(Self.oneDecimal(visits - previousVisits)),
                fluidsDifference: abs(Self.rounded(fluids - previousFluids))
            )
        }
    }

    // Halves round up, also below zero, as in the other apps
    static func rounded(_ value: Double) -> Double { (value + 0.5).rounded(.down) }
    static func oneDecimal(_ value: Double) -> Double { rounded(value * 10) / 10 }
    static func average(_ values: [Double], over count: Int) -> Double {
        count > 0 ? values.reduce(0, +) / Double(count) : 0
    }
    private static func trend(_ now: Double, _ before: Double) -> Trend {
        now > before ? .up : now < before ? .down : .stable
    }
}

/// Daily averages of one week, for the month chart.
public struct WeekAverages: Hashable, Sendable, Identifiable {
    /// The whole week, even when the period cuts it.
    public var first: Day
    public var last: Day
    public var averageVisits: Double
    public var averageFluids: Double
    public var leaks: Int
    public var id: Day { first }

    /// `firstWeekday` is 1 for Sunday and 2 for Monday, as in Calendar.
    public static func weeks(of days: [DayTotals], firstWeekday: Int) -> [WeekAverages] {
        let weeks = Dictionary(grouping: days) { $0.day.startOfWeek(firstWeekday: firstWeekday) }
        return weeks.sorted { $0.key < $1.key }.map { first, days in
            let count = days.count(where: \.countsInAverages)
            return WeekAverages(
                first: first,
                last: first.adding(days: 6),
                averageVisits: PeriodStats.average(days.map { Double($0.visits) }, over: count),
                averageFluids: PeriodStats.average(days.map(\.fluids), over: count),
                leaks: days.map(\.leaks).reduce(0, +)
            )
        }
    }
}

extension Day {
    /// 1 for Sunday … 7 for Saturday.
    public var weekday: Int {
        Calendar.utc.component(.weekday, from: Calendar.utc.date(from: DateComponents(year: year, month: month, day: day, hour: 12))!)
    }
    public func startOfWeek(firstWeekday: Int) -> Day {
        adding(days: -((weekday - firstWeekday + 7) % 7))
    }
}

/// The parts of the day that group entries on Today and in History.
public enum TimePeriod: String, CaseIterable, Sendable, Identifiable {
    case earlyMorning, morning, afternoon, evening, night
    public var id: String { rawValue }

    /// Start included, end not.
    public var hours: Range<Int> {
        switch self {
        case .earlyMorning: 0..<5
        case .morning: 5..<12
        case .afternoon: 12..<17
        case .evening: 17..<21
        case .night: 21..<24
        }
    }
    public init(hour: Int) {
        self = Self.allCases.first { $0.hours.contains(hour) } ?? .night
    }
    public init(_ date: Date, calendar: Calendar) {
        self.init(hour: calendar.component(.hour, from: date))
    }
}

public enum Greeting: String, Sendable {
    case morning, afternoon, evening

    /// "Boa tarde" and "buenas tardes" last until 20:00.
    public init(hour: Int, language: AppLanguage) {
        let eveningStarts = language == .en ? 18 : 20
        self = (5..<12).contains(hour) ? .morning : (12..<eveningStarts).contains(hour) ? .afternoon : .evening
    }
}
