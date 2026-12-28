import ElevaCore
import SwiftUI

/// One day at a time: the calendar, the filters and the day's entries by the
/// parts of the day. On a wide window, the chosen entry beside them.
struct HistoryView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.window) private var window
    @Environment(\.dynamicTypeSize) private var typeSize
    @ScaledMetric(relativeTo: .body) private var textScale = 1.0
    /// The chosen entry already opened as a form, by a tap or by folding.
    @State private var openedForm = false

    private var hasTwoPanes: Bool {
        // Cards wrap their text, so panes grow less than the text does
        window.isExpanded && WindowSize.fitsTwoPanes(
            window.width - WindowSize.railWidth, textScale: 1 + (textScale - 1) * 0.5, narrowest: 320
        )
    }

    /// The chosen entry, while it is in the diary and in the list.
    private var chosen: DiaryEntry? {
        guard let id = app.history.entry, let entry = app.store.entry(id) else { return nil }
        let isInList = Day(entry.date, in: app.store.calendar) == app.history.day
            && (app.history.filter == nil || app.history.filter == entry.type)
        return isInList ? entry : nil
    }

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            list.frame(maxWidth: hasTwoPanes ? 520 : ContentWidth.page)
            if hasTwoPanes {
                RowSeparatorVertical()
                EntryDetail(entry: chosen).frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .frame(maxWidth: hasTwoPanes ? ContentWidth.twoPanes : ContentWidth.page)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onChange(of: hasTwoPanes) { _, isWide in
            if isWide {
                openedForm = false
            } else if let chosen, !openedForm, app.router.tab == .history, app.router.history.isEmpty, app.router.sheet == nil {
                // Folding keeps the open entry in view: as its form, once
                openedForm = true
                app.router.present(.edit(chosen.id))
            }
        }
        .onChange(of: app.router.sheet) { _, sheet in
            // Back from the form nothing stays chosen, or unfolding and
            // folding again would open it once more
            if sheet == nil, openedForm, !hasTwoPanes {
                openedForm = false
                app.history.entry = nil
            }
        }
    }

    @ViewBuilder private var list: some View {
        if window.isShort || typeSize.isAccessibilitySize {
            // On its side, or with very large text, there is no room to keep
            // the calendar in place
            DayList(hasTwoPanes: hasTwoPanes, chosen: chosen?.id, choose: choose) { header }
        } else {
            VStack(spacing: 0) {
                header
                DayList(hasTwoPanes: hasTwoPanes, chosen: chosen?.id, choose: choose) {}
            }
        }
    }

    private var header: some View {
        VStack(spacing: 0) {
            CalendarHeader(day: app.history.day, firstWeekday: app.formats.calendar.firstWeekday, isPlain: hasTwoPanes)
                // A chosen first day of the week moves every page
                .id(app.formats.calendar.firstWeekday)
            FilterChips()
            DayHeader()
        }
    }

    private func choose(_ entry: DiaryEntry) {
        app.history.entry = entry.id
        guard !hasTwoPanes else { return }
        openedForm = true
        app.router.present(.edit(entry.id))
    }
}

struct RowSeparatorVertical: View {
    @Environment(\.pixelLength) private var pixel
    var body: some View { Color(uiColor: .separator).frame(width: pixel).ignoresSafeArea(edges: .bottom).accessibilityHidden(true) }
}

// MARK: - The day

/// "Today", "Yesterday" or the date, with the day's totals: one heading.
private struct DayHeader: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let t = app.texts
        let day = app.history.day
        let date = app.formats.weekdayAndDay(app.date(day))
        let title = day == app.store.today ? t("history.today")
            : day == app.store.today.adding(days: -1) ? t("history.yesterday") : date
        let entries = app.store.entriesByDay[day] ?? []
        let totals = DayTotals(day, entries: entries, calendar: app.store.calendar)
        AdaptiveRow {
            Text(title).font(.headline)
            Spacer(minLength: 0)
            if !entries.isEmpty {
                // Wraps when very large text needs the width
                let isStacked = typeSize > .xxLarge
                let layout = isStacked ? AnyLayout(FlowLayout(spacing: Space.md)) : AnyLayout(HStackLayout(spacing: Space.md))
                layout {
                    stat(.urination, app.formats.number(totals.visits))
                    stat(.fluid, "\(app.formats.number(totals.fluids)) ml")
                    if totals.leaks > 0 { stat(.leak, app.formats.number(totals.leaks)) }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, Space.lg)
        .padding(.top, Space.xs)
        .padding(.bottom, Space.sm)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken(
            title, title == date ? nil : date, entries.isEmpty ? nil : app.spokenTotals(totals)
        ))
        .accessibilityAddTraits(.isHeader)
        .accessibilityIdentifier("history-day-title")
    }

    private func stat(_ type: EntryType, _ value: String) -> some View {
        HStack(spacing: Space.xs) {
            Image(systemName: type.symbol).font(.caption).foregroundStyle(type.accent.color)
            Text(value).font(.footnote.weight(.semibold)).foregroundStyle(type == .leak ? type.accent.color : .ink)
        }
    }
}

extension AppModel {
    /// "8 bathroom visits, 1780 millilitres, 1 leak".
    func spokenTotals(_ totals: DayTotals) -> String {
        spoken(
            texts("a11y.history.voidCount", count: totals.visits),
            texts("a11y.history.millilitres", count: totals.fluids.count, shown: formats.number(totals.fluids)),
            totals.leaks > 0 ? texts("a11y.history.leakCount", count: totals.leaks) : nil
        )
    }
}

private struct DayList<Header: View>: View {
    @Environment(AppModel.self) private var app
    @Environment(\.window) private var window
    @Environment(\.dynamicTypeSize) private var typeSize
    let hasTwoPanes: Bool
    let chosen: DiaryEntry.ID?
    let choose: (DiaryEntry) -> Void
    /// Only when it scrolls with the list.
    @ViewBuilder let header: Header
    private var hasHeader: Bool { Header.self != EmptyView.self }

    var body: some View {
        let history = app.history
        let entries = (app.store.entriesByDay[history.day] ?? [])
            .filter { history.filter == nil || $0.type == history.filter }
            .sorted { $0.date < $1.date }
        let byPeriod = Dictionary(grouping: entries) { TimePeriod($0.date, calendar: app.store.calendar) }
        ScrollViewReader { proxy in
            ScrollView {
                VStack(spacing: 0) {
                    header.id("top")
                    if entries.isEmpty {
                        emptyState
                    } else {
                        VStack(spacing: Space.sm) {
                            ForEach(TimePeriod.allCases.filter { byPeriod[$0] != nil }) { period in
                                self.period(period, byPeriod[period] ?? [])
                            }
                        }
                        .padding(.bottom, Space.lg)
                        .id(history.day)
                    }
                }
            }
            .defaultScrollAnchor(entries.isEmpty && !hasHeader ? .center : .top, for: .alignment)
            .scrollBounceBehavior(.basedOnSize)
            .accessibilityIdentifier("history-scroll")
            .safeAreaInset(edge: .bottom, spacing: 0) { if entries.isEmpty { addHint } }
            .onChange(of: app.router.scrollsToTop) {
                guard app.router.tab == .history else { return }
                withMotion { proxy.scrollTo(hasHeader ? AnyHashable("top") : AnyHashable(history.day), anchor: .top) }
            }
        }
    }

    private func period(_ period: TimePeriod, _ entries: [DiaryEntry]) -> some View {
        let name = app.texts("timePeriod.\(period.rawValue)")
        let isOpen = app.history.expanded.contains(period)
        return VStack(spacing: 0) {
            Button { withAnimation(.easeInOut(duration: 0.25)) { app.history.toggle(period) } } label: {
                HStack(spacing: Space.sm) {
                    Image(systemName: period.symbol).font(.footnote).foregroundStyle(period.color).frame(minWidth: 22)
                    Text(name).font(.subheadline.weight(.semibold)).foregroundStyle(Color.inkSecondary)
                    Text(app.formats.number(entries.count))
                        .font(.caption.weight(.semibold)).foregroundStyle(Color.inkSecondary)
                        .padding(.horizontal, Space.sm).padding(.vertical, Space.xxs)
                        .background(Color.surface, in: .capsule)
                        .fixedSize()
                    if typeSize.isAccessibilitySize {
                        Spacer(minLength: 0)
                    } else {
                        Rectangle().fill(Color.line).frame(height: 1)
                    }
                    Image(systemName: "chevron.down")
                        .font(.footnote.weight(.semibold)).foregroundStyle(Color.inkSecondary)
                        .rotationEffect(.degrees(isOpen ? 180 : 0))
                }
                .padding(.horizontal, Space.lg)
                .frame(minHeight: Space.touch)
            }
            .buttonStyle(.row)
            .disclosure(
                spoken(name, app.texts("a11y.history.entryCount", count: entries.count)),
                isOpen: Binding { isOpen } set: { if $0 != isOpen { app.history.toggle(period) } }
            )
            .accessibilityAddTraits(.isHeader)
            .accessibilityIdentifier("history-period-\(period.rawValue)")
            if isOpen {
                VStack(spacing: 0) {
                    ForEach(entries) { entry in
                        TimelineRow(
                            entry: entry, isFirst: entry.id == entries.first?.id, isLast: entry.id == entries.last?.id,
                            isChosen: hasTwoPanes && entry.id == chosen, isWide: hasTwoPanes
                        ) { choose(entry) }
                    }
                }
                .transition(.opacity)
            }
        }
    }

    /// Points at the "+" in the bottom bar. In the rail it is at the top, and
    /// very large text needs the room.
    @ViewBuilder private var addHint: some View {
        if window.isCompact, !hasHeader {
            VStack(spacing: Space.xs) {
                Text(app.texts("history.tapToAdd")).font(.subheadline)
                Image(systemName: "chevron.compact.down").font(.title)
            }
            .foregroundStyle(Color.inkSecondary)
            .padding(.bottom, Space.md)
            .frame(maxWidth: .infinity)
            .accessibilityHidden(true)
        }
    }

    private var emptyState: some View {
        let t = app.texts
        return VStack(spacing: Space.sm) {
            Image(systemName: "calendar").font(.system(size: 52, weight: .light)).foregroundStyle(Color.inkTertiary)
                .accessibilityHidden(true)
                .padding(.bottom, Space.sm)
            Text(t("history.noDataForDay")).font(.title3.weight(.semibold)).accessibilityAddTraits(.isHeader)
            Text(t(app.history.day == app.store.today ? "history.startTracking" : "history.noEntriesForDate"))
                .font(.subheadline)
        }
        .multilineTextAlignment(.center)
        .foregroundStyle(Color.inkSecondary)
        .padding(Space.xl)
        .frame(maxWidth: .infinity)
    }
}

// MARK: - Filters

private struct FilterChips: View {
    @Environment(AppModel.self) private var app
    @State private var hidden = (left: false, right: false)

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal) {
                HStack(spacing: Space.sm) {
                    chip(nil)
                    ForEach(EntryType.allCases, id: \.self) { chip($0) }
                }
                .padding(.horizontal, Space.lg)
            }
            .scrollIndicators(.hidden)
            .onScrollGeometryChange(for: [Bool].self) { geometry in
                [
                    geometry.contentOffset.x > 5,
                    geometry.contentOffset.x + geometry.containerSize.width < geometry.contentSize.width - 5,
                ]
            } action: { _, edges in hidden = (edges[0], edges[1]) }
            .mask {
                // Faded edges show that there is more
                HStack(spacing: 0) {
                    LinearGradient(colors: [.black.opacity(hidden.left ? 0 : 1), .black], startPoint: .leading, endPoint: .trailing)
                        .frame(width: 28)
                    Color.black
                    LinearGradient(colors: [.black, .black.opacity(hidden.right ? 0 : 1)], startPoint: .leading, endPoint: .trailing)
                        .frame(width: 28)
                }
            }
            .onChange(of: app.history.filter, initial: true) { _, filter in
                withMotion { proxy.scrollTo(filter?.rawValue ?? "all") }
            }
        }
        .padding(.vertical, Space.xs)
    }

    private func chip(_ type: EntryType?) -> some View {
        let isSelected = app.history.filter == type
        let label = app.texts(type.map { "entry.\($0.rawValue)" } ?? "history.all")
        let count = app.store.entries.count { type == nil || $0.type == type }
        let id = type?.rawValue ?? "all"
        return Button {
            if !isSelected { Haptics.selection() }
            app.history.filter = type
        } label: {
            HStack(spacing: Space.sm) {
                Image(systemName: isSelected ? "checkmark" : type?.symbol ?? "list.bullet")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(isSelected ? Color.tealDark : type?.accent.color ?? .inkSecondary)
                Text(label).font(.subheadline.weight(.medium))
                if count > 0 {
                    Text(app.formats.number(count))
                        .font(.subheadline).foregroundStyle(isSelected ? Color.tealDark : .inkSecondary)
                }
            }
            .foregroundStyle(isSelected ? Color.tealDark : .ink)
            .padding(.horizontal, Space.md)
            .frame(minHeight: 34)
            .background(isSelected ? Color.tealContainer : .surface, in: .capsule)
            .overlay { Capsule().strokeBorder(isSelected ? Color.teal : .outline, lineWidth: 1) }
            .frame(minHeight: Space.touch)
            .contentShape(.rect)
        }
        .buttonStyle(.dim)
        .id(id)
        .accessibilityLabel(spoken(label, app.texts("a11y.history.entryCount", count: count)))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityIdentifier("filter-\(id)")
    }
}
