import ElevaCore
import SwiftUI

enum SummaryPeriod: String, CaseIterable {
    case week, month
    var days: Int { self == .week ? 7 : 30 }
}

/// Charts and averages of the last 7 or 30 days: counts of what was logged,
/// without saying whether they are good.
struct SummarySection: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dynamicTypeSize) private var typeSize
    @Binding var period: SummaryPeriod

    var body: some View {
        let t = app.texts
        let store = app.store
        let days = DayTotals.days(
            period.days * 2, endingOn: store.today, entries: store.entriesByDay, calendar: store.calendar
        )
        let current = Array(days.suffix(period.days))
        let stats = PeriodStats(current, previous: Array(days.prefix(period.days)), target: store.fluidTarget)
        VStack(alignment: .leading, spacing: Space.md) {
            AdaptiveRow {
                Text(t("insights.title")).font(.headline).accessibilityAddTraits(.isHeader)
                Spacer(minLength: 0)
                Picker(t("a11y.today.periodPicker"), selection: $period) {
                    ForEach(SummaryPeriod.allCases, id: \.self) { Text(t("insights.\($0.rawValue)")).tag($0) }
                }
                .pickerStyle(.segmented)
                .fixedSize()
                .sensoryFeedback(.selection, trigger: period)
                .accessibilityIdentifier("today-period-picker")
            }
            switch period {
            case .week: WeekChart(days: current, target: store.settings.goals.fluidTarget)
            case .month: MonthChart(days: current, target: store.settings.goals.fluidTarget)
            }
            cards(stats)
            if period == .week {
                Text(t("insights.fluidBalance")).font(.headline).accessibilityAddTraits(.isHeader).padding(.top, Space.md)
                BalanceChart(days: current)
            }
            Text(t("disclaimer.text"))
                .font(.footnote)
                .foregroundStyle(Color.inkSecondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, Space.sm)
                .padding(.top, Space.xs)
            LinkButton(text: t("home.exportData"), symbol: "square.and.arrow.up") { app.router.present(.export) }
        }
    }

    private func cards(_ stats: PeriodStats) -> some View {
        let t = app.texts
        let formats = app.formats
        let hasTarget = app.store.settings.goals.fluidTarget != nil
        let row = typeSize > .xxLarge
            ? AnyLayout(VStackLayout(spacing: Space.sm)) : AnyLayout(EqualHeightRow(spacing: Space.sm))
        return VStack(spacing: Space.md) {
            row {
                InsightCard(
                    title: t("insights.avgFluids"), value: "\(formats.number(stats.averageFluids)) ml",
                    accent: EntryType.fluid.accent, symbol: EntryType.fluid.symbol,
                    trend: stats.comparison?.fluids, difference: difference(stats.comparison?.fluidsDifference, unit: " ml"), period: period
                )
                InsightCard(
                    title: t("insights.avgVoids"), value: formats.number(stats.averageVisits),
                    accent: EntryType.urination.accent, symbol: EntryType.urination.symbol,
                    trend: stats.comparison?.visits, difference: difference(stats.comparison?.visitsDifference), period: period
                )
                if hasTarget {
                    InsightCard(
                        title: t("insights.fluidGoalReached"), value: "\(stats.daysOnTarget)/\(stats.days)",
                        spokenValue: t("a11y.today.daysOf", ["count": "\(stats.daysOnTarget)", "total": "\(stats.days)"]),
                        accent: .amber, symbol: "trophy.fill"
                    )
                }
            }
            InsightCard(
                title: t("insights.nightVoidsBetween", [
                    "range": formats.hours(from: DayTotals.nightHours.start, to: DayTotals.nightHours.end),
                ]),
                value: formats.number(stats.nightVisits), accent: .indigo, symbol: TimePeriod.night.symbol,
                subtitle: t("insights.nightVoidsAvg", ["value": formats.number(stats.averageNightVisits)])
            )
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("today-insight-cards")
    }

    /// Nothing when it is the same.
    private func difference(_ value: Double?, unit: String = "") -> String? {
        guard let value, value > 0 else { return nil }
        return app.formats.number(value) + unit
    }
}

/// One figure of the summary.
private struct InsightCard: View {
    @Environment(AppModel.self) private var app
    let title: String
    let value: String
    var spokenValue: String?
    let accent: Accent
    let symbol: String
    var trend: Trend?
    var difference: String?
    var period = SummaryPeriod.week
    var subtitle: String?

    var body: some View {
        VStack(spacing: Space.xs) {
            IconBadge(symbol: symbol, accent: accent).padding(.bottom, Space.xs)
            Text(value).font(.title3.weight(.semibold))
            Text(title).font(.footnote).foregroundStyle(Color.inkSecondary)
            if let difference, let trend {
                // One neutral colour: more or less is neither good nor bad
                let since = app.texts(period == .week ? "insights.vsLastWeek" : "insights.vsLastMonth")
                Text("\(Image(systemName: trend == .up ? "arrow.up.right" : "arrow.down.right")) \(difference) \(since)")
                    .font(.caption).foregroundStyle(Color.inkSecondary)
            } else if let subtitle {
                Text(subtitle).font(.caption).foregroundStyle(Color.inkSecondary)
            }
        }
        .multilineTextAlignment(.center)
        .padding(.vertical, Space.md)
        .padding(.horizontal, Space.sm)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .card()
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken(title, spokenValue ?? value, spokenTrend ?? subtitle))
    }

    private var spokenTrend: String? {
        guard let difference, let trend, trend != .stable else { return nil }
        return app.texts(trend == .up ? "a11y.today.trendUp" : "a11y.today.trendDown", ["value": difference])
    }
}

/// Columns of the same width, all as tall as the tallest.
nonisolated struct EqualHeightRow: Layout {
    var spacing: CGFloat = Space.sm

    private func columnWidth(_ width: CGFloat, _ count: Int) -> CGFloat {
        max((width - spacing * CGFloat(max(count - 1, 0))) / CGFloat(max(count, 1)), 0)
    }
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 320
        let column = ProposedViewSize(width: columnWidth(width, subviews.count), height: nil)
        return CGSize(width: width, height: subviews.map { $0.sizeThatFits(column).height }.max() ?? 0)
    }
    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let width = columnWidth(bounds.width, subviews.count)
        for (index, subview) in subviews.enumerated() {
            subview.place(
                at: CGPoint(x: bounds.minX + CGFloat(index) * (width + spacing), y: bounds.minY),
                proposal: ProposedViewSize(width: width, height: bounds.height)
            )
        }
    }
}
