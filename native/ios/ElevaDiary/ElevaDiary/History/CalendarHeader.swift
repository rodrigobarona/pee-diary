import ElevaCore
import SwiftUI

/// The month, and a week that swipes to the one before and after.
struct CalendarHeader: View {
    @Environment(AppModel.self) private var app
    /// The first day of the week that shows. It has a value from the start: the
    /// strip opens on it.
    @State private var week: Day?
    @State private var picksDate = false

    /// Without its own background, beside another pane.
    let isPlain: Bool

    init(day: Day, firstWeekday: Int, isPlain: Bool) {
        self.isPlain = isPlain
        _week = State(initialValue: day.startOfWeek(firstWeekday: firstWeekday))
    }

    var body: some View {
        let t = app.texts
        let formats = app.formats
        let weeks = Weeks(app)
        let shown = week ?? weeks.start(of: app.history.day)
        let isCurrentWeek = shown == weeks.start(of: app.store.today)
        VStack(spacing: Space.xs) {
            HStack {
                Button { picksDate = true } label: {
                    HStack(spacing: Space.sm) {
                        Image(systemName: "calendar").foregroundStyle(Color.teal)
                        // The middle of the week says which month it is
                        Text(formats.monthAndYear(app.date(shown.adding(days: 3))).capitalizedFirst)
                            .font(.headline).lineLimit(1).minimumScaleFactor(0.7)
                        Image(systemName: "chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(Color.inkSecondary)
                    }
                    .frame(minHeight: Space.touch)
                    .contentShape(.rect)
                }
                .accessibilityLabel(formats.monthAndYear(app.date(shown.adding(days: 3))))
                .accessibilityHint(t("a11y.history.chooseDateHint"))
                .accessibilityIdentifier("history-month-picker")
                .popover(isPresented: $picksDate) { MonthPicker(isPresented: $picksDate) }
                Spacer()
                if !isCurrentWeek {
                    Button { select(app.store.today) } label: {
                        Text(t("history.today"))
                            .font(.subheadline.weight(.semibold)).foregroundStyle(Color.teal)
                            .padding(.horizontal, Space.md).frame(minHeight: 32)
                            .background(Color.tealSubtle, in: .capsule)
                            .frame(minHeight: Space.touch)
                            .contentShape(.rect)
                    }
                    .accessibilityHint(t("a11y.history.goToTodayHint"))
                    .accessibilityIdentifier("history-today")
                }
            }
            .buttonStyle(.dim)
            .padding(.horizontal, Space.lg)
            HStack(spacing: 0) {
                ForEach(formats.weekdays, id: \.self) { date in
                    Text(formats.weekdayLetter(date))
                        .font(.caption.weight(.medium)).foregroundStyle(Color.inkSecondary).frame(maxWidth: .infinity)
                }
            }
            .padding(.horizontal, Space.sm)
            .accessibilityHidden(true)
            ScrollView(.horizontal) {
                LazyHStack(spacing: 0) {
                    ForEach(weeks.starts, id: \.self) { start in
                        HStack(spacing: 0) {
                            ForEach(0..<7, id: \.self) { index in
                                DayCell(day: start.adding(days: index), isFirstOfWeek: index == 0, isOtherMonth: start.adding(days: index).month != start.month) {
                                    select(start.adding(days: index))
                                } move: { move(by: $0, in: weeks) }
                            }
                        }
                        .padding(.horizontal, Space.sm)
                        .containerRelativeFrame(.horizontal)
                    }
                }
                .scrollTargetLayout()
            }
            .scrollTargetBehavior(.paging)
            .scrollIndicators(.hidden)
            .scrollPosition(id: $week, anchor: .leading)
            .accessibilityIdentifier("history-week-strip")
            .fixedSize(horizontal: false, vertical: true)
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .padding(.bottom, Space.sm)
        .background(isPlain ? Color.clear : .surface)
        .overlay(alignment: .bottom) { if !isPlain { RowSeparator(inset: 0) } }
        .onChange(of: app.history.day) { _, day in
            let start = weeks.start(of: day)
            if week != start { withMotion { week = start } }
        }
    }

    private func select(_ day: Day) {
        if day != app.history.day { Haptics.selection() }
        app.history.day = day
        // The day may be the same and its week swiped away
        let start = Weeks(app).start(of: day)
        if week != start { withMotion { week = start } }
    }

    private func move(by offset: Int, in weeks: Weeks) {
        let next = (week ?? weeks.start(of: app.history.day)).adding(days: offset * 7)
        guard weeks.starts.contains(next) else { return }
        withMotion { week = next }
        let formats = app.formats
        let days = "\(formats.shortDay(app.date(next))) – \(formats.shortDay(app.date(next.adding(days: 6))))"
        AccessibilityNotification.Announcement(days).post()
    }
}

/// The weeks that the strip can show: from a year before the first entry to
/// this week, or the week of an entry after it.
private struct Weeks {
    let starts: [Day]
    let firstWeekday: Int

    init(_ app: AppModel) {
        firstWeekday = app.formats.calendar.firstWeekday
        let range = app.historyRange
        let first = range.first.startOfWeek(firstWeekday: firstWeekday)
        let last = range.last.startOfWeek(firstWeekday: firstWeekday)
        var starts: [Day] = []
        var week = first
        while week <= last {
            starts.append(week)
            week = week.adding(days: 7)
        }
        self.starts = starts
    }

    func start(of day: Day) -> Day { day.startOfWeek(firstWeekday: firstWeekday) }
}

extension AppModel {
    /// The days History can go to. Always includes the one it shows.
    var historyRange: DayRange {
        let today = store.today
        let days = store.entriesByDay.keys
        let first = min(days.min() ?? today, today, history.day)
        let last = max(days.max() ?? today, today, history.day)
        return DayRange(first: first.adding(days: -365), last: last)
    }
}

extension String {
    /// For dates at the start of a line: Spanish and Portuguese write months
    /// in lower case.
    var capitalizedFirst: String { prefix(1).uppercased() + dropFirst() }
}

private struct DayCell: View {
    @Environment(AppModel.self) private var app
    @Environment(\.accessibilityDifferentiateWithoutColor) private var needsShapes
    let day: Day
    let isFirstOfWeek: Bool
    let isOtherMonth: Bool
    let select: () -> Void
    let move: (Int) -> Void

    var body: some View {
        let t = app.texts
        let date = app.date(day)
        let isSelected = day == app.history.day
        let isToday = day == app.store.today
        let entries = app.store.entriesByDay[day] ?? []
        Button(action: select) {
            VStack(spacing: Space.xxs) {
                // The month's name on its 1st, when a week has two
                Text(day.day == 1 && !isFirstOfWeek ? app.formats.month(date) : " ")
                    .font(.caption2.weight(.semibold)).foregroundStyle(Color.teal).lineLimit(1).minimumScaleFactor(0.7)
                Text(app.formats.number(day.day))
                    .font(.callout.weight(isSelected || isToday ? .semibold : .regular))
                    .foregroundStyle(isSelected ? Color.white : isToday ? .teal : isOtherMonth ? .inkTertiary : .ink)
                    .frame(minWidth: 38, minHeight: 38)
                    .background { if isSelected { Circle().fill(Color.teal) } }
                    .overlay { if isToday, !isSelected { Circle().strokeBorder(Color.teal, lineWidth: 1.5) } }
                HStack(spacing: 3) {
                    ForEach(EntryType.allCases.filter { type in entries.contains { $0.type == type } }, id: \.self) { type in
                        dot(type).fill(type.fill).frame(width: 6, height: 6)
                    }
                }
                .frame(height: 8)
            }
            .frame(maxWidth: .infinity)
            .contentShape(.rect)
        }
        .buttonStyle(.dim)
        .accessibilityLabel(spoken(
            app.formats.weekdayAndDay(date), isToday ? t("history.today") : nil,
            entries.isEmpty ? nil : app.spokenTotals(DayTotals(day, entries: entries, calendar: app.store.calendar))
        ))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityAction(named: t("a11y.history.previousWeek")) { move(-1) }
        .accessibilityAction(named: t("a11y.history.nextWeek")) { move(1) }
        .accessibilityIdentifier("history-day-\(day.key)")
    }

    /// Also a shape for each kind of entry, for who asked the phone for more
    /// than colours.
    private func dot(_ type: EntryType) -> AnyShape {
        guard needsShapes else { return AnyShape(.circle) }
        return switch type {
        case .urination: AnyShape(.circle)
        case .fluid: AnyShape(.rect)
        case .leak: AnyShape(Triangle())
        }
    }
}

private nonisolated struct Triangle: Shape {
    func path(in rect: CGRect) -> Path {
        Path { path in
            path.addLines([
                CGPoint(x: rect.midX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.maxY), CGPoint(x: rect.minX, y: rect.maxY),
            ])
            path.closeSubpath()
        }
    }
}

/// The system's month calendar, from the month's name.
private struct MonthPicker: View {
    @Environment(AppModel.self) private var app
    @Binding var isPresented: Bool

    var body: some View {
        let calendar = app.formats.calendar
        let range = app.historyRange
        ViewThatFits(in: .vertical) {
            picker(calendar, range)
            ScrollView { picker(calendar, range) }
        }
        .presentationCompactAdaptation(.popover)
    }

    private func picker(_ calendar: Calendar, _ range: DayRange) -> some View {
        DatePicker(
            app.texts("time.date"),
            selection: Binding { app.date(app.history.day) } set: { date in
                let day = Day(date, in: calendar)
                if day != app.history.day { Haptics.selection() }
                app.history.day = day
                isPresented = false
            },
            in: app.date(range.first)...app.date(range.last),
            displayedComponents: .date
        )
        .datePickerStyle(.graphical)
        .labelsHidden()
        .frame(width: 320)
        .padding(Space.md)
        .accessibilityIdentifier("history-month-picker-card")
    }
}
