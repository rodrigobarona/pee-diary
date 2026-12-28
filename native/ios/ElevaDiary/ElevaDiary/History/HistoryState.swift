import ElevaCore
import Foundation

/// What History shows. It outlives the screen, so Today can open it on a day,
/// and folding the phone keeps the place.
@Observable
final class HistoryState {
    var day: Day
    /// The entry chosen in the list. On a wide window its details show beside
    /// it.
    var entry: DiaryEntry.ID?
    var filter: EntryType?
    var expanded = Set(TimePeriod.allCases)

    init(day: Day) { self.day = day }

    /// Opens a day: with all of it, one kind of entry, or one part of the day.
    func show(_ day: Day, filter: EntryType? = nil, period: TimePeriod? = nil) {
        self.day = day
        self.filter = filter
        entry = nil
        expanded = period.map { [$0] } ?? Set(TimePeriod.allCases)
    }

    func toggle(_ period: TimePeriod) {
        if expanded.remove(period) == nil { expanded.insert(period) }
    }
}
