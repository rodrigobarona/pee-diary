import ElevaCore
import SwiftUI

/// Today's totals, the day by its parts, and the summary of the last week or
/// month.
struct TodayView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.window) private var window
    @ScaledMetric(relativeTo: .body) private var textScale = 1.0
    @State private var period = SummaryPeriod.week

    private static let sidePane: CGFloat = 300

    private var hasTwoPanes: Bool {
        window.isExpanded && WindowSize.fitsTwoPanes(
            window.width - WindowSize.railWidth - Space.xxl, textScale: textScale, narrowest: Self.sidePane
        )
    }

    var body: some View {
        let entries = app.store.entriesByDay[app.store.today] ?? []
        ScrollViewReader { proxy in
            ScrollView {
                VStack(spacing: 0) {
                    header { withMotion { proxy.scrollTo("summary", anchor: .top) } }
                    if entries.isEmpty { emptyHint }
                    if hasTwoPanes {
                        HStack(alignment: .top, spacing: Space.xl) {
                            VStack(spacing: Space.xl) {
                                TodayTotals(entries: entries)
                                SummarySection(period: $period).id("summary")
                            }
                            TodayActivity(entries: entries)
                                .frame(minWidth: Self.sidePane * max(1, textScale), maxWidth: 400)
                                .containerRelativeFrame(.horizontal) { width, _ in min(width * 0.38, 400) }
                        }
                    } else {
                        VStack(spacing: Space.xl) {
                            TodayTotals(entries: entries)
                            TodayActivity(entries: entries)
                            SummarySection(period: $period).id("summary")
                        }
                    }
                }
                .padding(.horizontal, Space.lg)
                .padding(.top, Space.sm)
                .padding(.bottom, Space.xl)
                .column(hasTwoPanes ? ContentWidth.twoPanes : ContentWidth.page)
                .id("top")
            }
            .accessibilityIdentifier("today-scroll")
            .onChange(of: app.router.scrollsToTop) {
                if app.router.tab == .today { withMotion { proxy.scrollTo("top", anchor: .top) } }
            }
        }
    }

    private func header(showSummary: @escaping () -> Void) -> some View {
        let now = Date.now
        let hour = app.store.calendar.component(.hour, from: now)
        let greeting = app.texts("greeting.\(Greeting(hour: hour, language: app.language).rawValue)")
        return AdaptiveRow {
            VStack(alignment: .leading, spacing: Space.xxs) {
                Text(greeting).font(.subheadline).foregroundStyle(Color.inkSecondary)
                Text(app.formats.weekdayAndDay(now)).font(.headline)
            }
            .accessibilityElement(children: .combine)
            Spacer(minLength: 0)
            StreakBadge(days: app.store.streak.currentStreak, action: showSummary)
        }
        .padding(.bottom, Space.xl)
    }

    private var emptyHint: some View {
        VStack(spacing: Space.xs) {
            Text(app.texts("home.noEntries")).font(.headline)
            // "The + button below": in the rail it is at the top
            if window.isCompact { Text(app.texts("home.addFirst")).font(.subheadline).foregroundStyle(Color.inkSecondary) }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .padding(Space.lg)
        .card()
        .accessibilityElement(children: .combine)
        .padding(.bottom, Space.lg)
    }
}

/// Days in a row with entries. One neutral colour whatever the number: more is
/// not healthier.
private struct StreakBadge: View {
    @Environment(AppModel.self) private var app
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let days: Int
    let action: () -> Void

    var body: some View {
        if days > 0 {
            let t = app.texts
            let number = app.formats.number(days)
            Button(action: action) {
                HStack(spacing: Space.xs) {
                    Image(systemName: "flame.fill")
                        .symbolEffect(.bounce, options: reduceMotion ? .nonRepeating.speed(0) : .nonRepeating, value: days)
                    Text("\(number) \(t(days == 1 ? "streak.day" : "streak.days"))")
                }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Accent.amber.color)
                .padding(.horizontal, Space.md)
                .padding(.vertical, Space.xs)
                .frame(minHeight: 32)
                .background(Accent.amber.container, in: .capsule)
                .frame(minHeight: Space.touch)
                .contentShape(.rect)
            }
            .buttonStyle(.dim)
            .accessibilityLabel(t("a11y.today.streak", count: days, shown: number))
            .accessibilityHint(t("a11y.today.streakHint"))
        }
    }
}

// MARK: - Totals

private struct TodayTotals: View {
    @Environment(AppModel.self) private var app
    let entries: [DiaryEntry]
    @State private var asksAbout: EntryType?

    var body: some View {
        let t = app.texts
        let totals = DayTotals(app.store.today, entries: entries, calendar: app.store.calendar)
        let target = app.store.settings.goals.fluidTarget
        VStack(spacing: Space.md) {
            card(.fluid, label: t("home.summary.fluids"), spoken: fluidsLabel(totals.fluids, target: target)) {
                HStack(alignment: .firstTextBaseline, spacing: 0) {
                    Text(app.formats.number(totals.fluids) + (target == nil ? " ml" : ""))
                        .font(.title3.weight(.semibold)).foregroundStyle(EntryType.fluid.accent.color)
                    if let target {
                        Text("/\(app.formats.number(target)) ml").font(.subheadline).foregroundStyle(Color.inkSecondary)
                    }
                }
            } below: {
                if let target { TargetBar(progress: totals.fluids / target) }
            }
            card(.urination, label: t("home.summary.voids"), spoken: count(t("home.summary.voids"), totals.visits)) {
                Text(app.formats.number(totals.visits))
                    .font(.title3.weight(.semibold)).foregroundStyle(EntryType.urination.accent.color)
            } below: {}
            card(
                .leak, label: t("home.summary.leaks"),
                spoken: totals.leaks == 0
                    ? spoken(t("home.summary.leaks"), t("home.noLeaks")) : count(t("home.summary.leaks"), totals.leaks)
            ) {
                if totals.leaks == 0 {
                    Text(t("home.noLeaks"))
                        .font(.subheadline).foregroundStyle(Color.inkSecondary)
                        .padding(.horizontal, Space.md).padding(.vertical, Space.xs)
                        .background(Color.muted, in: .capsule)
                } else {
                    Text(app.formats.number(totals.leaks)).font(.title3.weight(.semibold))
                }
            } below: {}
            LinkButton(text: t(target == nil ? "home.setTarget" : "home.editGoals"), symbol: "target") {
                app.router.present(.goals)
            }
        }
    }

    private func count(_ label: String, _ value: Int) -> String { spoken(label, app.formats.number(value)) }

    private func fluidsLabel(_ fluids: Double, target: Double?) -> String {
        var values = ["label": app.texts("home.summary.fluids"), "value": app.formats.number(fluids)]
        guard let target else { return app.texts("a11y.today.statFluids", values) }
        values["target"] = app.formats.number(target)
        return app.texts("a11y.today.statWithTarget", values)
    }

    private func card(
        _ type: EntryType, label: String, spoken: String,
        @ViewBuilder value: () -> some View, @ViewBuilder below: () -> some View
    ) -> some View {
        Button { asksAbout = type } label: {
            VStack(alignment: .leading, spacing: Space.md) {
                AdaptiveRow(spacing: Space.md) {
                    HStack(spacing: Space.md) {
                        IconBadge(symbol: type.symbol, accent: type.accent)
                        Text(label).font(.headline)
                    }
                    Spacer(minLength: 0)
                    value()
                }
                below()
            }
            .multilineTextAlignment(.leading)
            .padding(Space.lg)
            .card()
        }
        .buttonStyle(.dim)
        .accessibilityLabel(spoken)
        .accessibilityHint(app.texts("a11y.today.statHint"))
        .accessibilityIdentifier("today-total-\(type.rawValue)")
        .confirmationDialog(
            app.texts("entry.\(type.rawValue)"),
            isPresented: Binding { asksAbout == type } set: { if !$0, asksAbout == type { asksAbout = nil } },
            titleVisibility: .visible
        ) {
            Button(app.texts("home.viewInHistory")) { app.showHistory(app.store.today, filter: type) }
            Button(app.texts("home.addNew")) { app.router.present(.add(type)) }
            Button(app.texts("common.cancel"), role: .cancel) {}
        }
    }
}

/// How far today's drinks are towards the user's own target.
private struct TargetBar: View {
    let progress: Double
    var body: some View {
        Capsule().fill(Color.muted)
            .frame(height: 8)
            .overlay {
                GeometryReader { proxy in
                    Capsule().fill(Color.coral)
                        .frame(width: proxy.size.width * min(max(progress, 0), 1))
                        .animation(.easeInOut(duration: 0.6), value: progress)
                }
            }
            .clipShape(.capsule)
            .accessibilityHidden(true)
    }
}

// MARK: - Activity

/// Today by its parts. Each opens in History.
private struct TodayActivity: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dynamicTypeSize) private var typeSize
    let entries: [DiaryEntry]

    var body: some View {
        let byPeriod = Dictionary(grouping: entries) { TimePeriod($0.date, calendar: app.store.calendar) }
        VStack(alignment: .leading, spacing: Space.md) {
            Text(app.texts("home.todayActivity")).font(.headline).accessibilityAddTraits(.isHeader)
            VStack(spacing: 0) {
                ForEach(TimePeriod.allCases) { period in
                    if period != .earlyMorning { RowSeparator() }
                    row(period, byPeriod[period] ?? [])
                }
            }
            .card()
        }
        .frame(maxWidth: .infinity)
    }

    /// To where the name starts; nothing when large text needs the width.
    private var indent: CGFloat { typeSize.isAccessibilitySize ? 0 : 32 }

    private func row(_ period: TimePeriod, _ entries: [DiaryEntry]) -> some View {
        let t = app.texts
        let formats = app.formats
        let name = t("timePeriod.\(period.rawValue)")
        let visits = entries.count { $0.type == .urination }
        let drinks = entries.compactMap { if case .fluid(let drink) = $0.details { drink.amount } else { nil } }
        let amount = formats.number(drinks.reduce(0, +))
        let leaks = entries.count { $0.type == .leak }
        return Button {
            app.showHistory(app.store.today, period: period)
        } label: {
            VStack(alignment: .leading, spacing: Space.sm) {
                AdaptiveRow {
                    HStack(spacing: Space.sm) {
                        Image(systemName: period.symbol)
                            .font(.subheadline).foregroundStyle(Color.teal).frame(minWidth: 24)
                        Text(name).font(.headline)
                    }
                    Spacer(minLength: 0)
                    Text(formats.hours(from: period.hours.lowerBound, to: period.hours.upperBound))
                        .font(.footnote).foregroundStyle(Color.inkSecondary)
                }
                if entries.isEmpty {
                    Text(t("timePeriod.noEntries")).font(.subheadline).foregroundStyle(Color.inkSecondary).padding(.leading, indent)
                } else {
                    FlowLayout(spacing: Space.lg) {
                        if visits > 0 { item(.urination, visits) }
                        if !drinks.isEmpty {
                            HStack(alignment: .firstTextBaseline, spacing: Space.xs) {
                                item(.fluid, drinks.count)
                                Text("(\(amount) ml)").font(.footnote).foregroundStyle(Color.inkSecondary)
                            }
                        }
                        if leaks > 0 { item(.leak, leaks) }
                    }
                    .padding(.leading, indent)
                }
            }
            .multilineTextAlignment(.leading)
            .padding(.horizontal, Space.lg)
            .padding(.vertical, Space.md)
        }
        .buttonStyle(.row)
        .accessibilityLabel(spoken(
            name,
            t("a11y.today.timeRange", [
                "start": formats.hour(period.hours.lowerBound), "end": formats.hour(period.hours.upperBound),
            ]),
            visits > 0 ? t("a11y.today.voids", count: visits) : nil,
            drinks.isEmpty ? nil : t("a11y.today.drinks", count: drinks.count, ["amount": amount]),
            leaks > 0 ? t("a11y.today.leaks", count: leaks) : nil,
            entries.isEmpty ? t("timePeriod.noEntries") : nil
        ))
        .accessibilityHint(t("a11y.today.periodHint"))
        .accessibilityIdentifier("today-period-\(period.rawValue)")
    }

    private func item(_ type: EntryType, _ count: Int) -> some View {
        HStack(spacing: Space.xs) {
            Image(systemName: type.symbol).font(.footnote).foregroundStyle(type.accent.color)
            Text("×\(app.formats.number(count))")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(type == .leak ? type.accent.color : .ink)
        }
    }
}
