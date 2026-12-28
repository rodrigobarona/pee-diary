import ElevaCore
import SwiftUI

/// Pairs of bars, one pair for each day or week. Each pair is a button that
/// opens that day in History and says its numbers.
private struct PairChart: View {
    struct Pair: Identifiable {
        let day: Day
        /// From 0 to 1.
        let left: Double
        let right: Double
        let label: String
        var isCurrent = false
        var hasLeak = false
        let spoken: String
        var id: Day { day }
    }

    let label: String
    let pairs: [Pair]
    let leftColor: Color
    let rightColor: Color
    var height: CGFloat = 100
    var widestBar: CGFloat = 16
    var gap: CGFloat = 2
    var labelLines = 1
    var fades = false
    @Environment(AppModel.self) private var app

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            ForEach(pairs) { pair in
                Button { app.showHistory(pair.day) } label: { column(pair) }
                    .buttonStyle(.dim)
                    .accessibilityLabel(pair.spoken)
                    .accessibilityHint(app.texts("a11y.today.dayHint"))
            }
        }
        .background(alignment: .top) { grid.frame(height: height) }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(label)
    }

    private var grid: some View {
        ZStack {
            if fades {
                HorizontalLine().stroke(Color.line, style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
            }
            VStack {
                Spacer()
                Color.line.frame(height: 1)
            }
        }
    }

    private func column(_ pair: Pair) -> some View {
        VStack(spacing: Space.xs) {
            HStack(alignment: .bottom, spacing: gap) {
                bar(pair.left, leftColor)
                bar(pair.right, rightColor)
            }
            .padding(.horizontal, Space.xs)
            .frame(height: height, alignment: .bottom)
            .overlay(alignment: .top) {
                if pair.hasLeak { Circle().fill(EntryType.leak.fill).frame(width: 8, height: 8).padding(.top, 2) }
            }
            Text(pair.label)
                .font(.caption.weight(pair.isCurrent ? .bold : .medium))
                .foregroundStyle(pair.isCurrent ? Color.teal : .inkSecondary)
                .multilineTextAlignment(.center)
                .lineLimit(labelLines, reservesSpace: true)
                .minimumScaleFactor(0.8)
                .padding(.bottom, Space.xs)
        }
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        .frame(maxWidth: .infinity)
        .background {
            if pair.isCurrent { RoundedRectangle(cornerRadius: 6).fill(Color.aqua).padding(.horizontal, 2) }
        }
        .contentShape(.rect)
    }

    private func bar(_ value: Double, _ color: Color) -> some View {
        let shape = UnevenRoundedRectangle(topLeadingRadius: 3, topTrailingRadius: 3)
        return shape
            .fill(fades ? AnyShapeStyle(.linearGradient(
                colors: [color, color.opacity(0.5)], startPoint: .top, endPoint: .bottom
            )) : AnyShapeStyle(color))
            // Coral alone is too light to tell from the white of the card
            .overlay { shape.strokeBorder(color == .coral ? Color.coralOutline : color, lineWidth: value > 0 ? 1 : 0) }
            .frame(height: value > 0 ? max(value * (height - 8), 4) : 0)
            .frame(maxWidth: widestBar)
    }
}

private nonisolated struct HorizontalLine: Shape {
    func path(in rect: CGRect) -> Path {
        Path { path in
            path.move(to: CGPoint(x: rect.minX, y: rect.midY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.midY))
        }
    }
}

private struct ChartCard<Content: View>: View {
    @ScaledMetric(relativeTo: .footnote) private var dot = 8.0
    let legend: [(color: Color, text: String)]
    @ViewBuilder let content: Content

    var body: some View {
        VStack(spacing: Space.sm) {
            content
            RowSeparator(inset: 0)
            // The columns say what they are: this is for the eyes only
            FlowLayout(spacing: Space.lg, alignment: .center) {
                ForEach(legend, id: \.text) { item in
                    HStack(spacing: Space.xs) {
                        Circle().fill(item.color).frame(width: dot, height: dot)
                        Text(item.text).font(.footnote).foregroundStyle(Color.inkSecondary)
                    }
                }
            }
            .accessibilityHidden(true)
        }
        .padding(Space.md)
        .card()
    }
}

/// Bathroom visits and fluids of the last 7 days. The two have scales of
/// their own: the most visits of the days, and the target or the most drunk.
struct WeekChart: View {
    @Environment(AppModel.self) private var app
    let days: [DayTotals]
    let target: Double?

    var body: some View {
        let t = app.texts
        let formats = app.formats
        let mostVisits = Double(max(days.map(\.visits).max() ?? 0, 1))
        let mostFluids = max(target ?? 0, days.map(\.fluids).max() ?? 0, 1)
        var legend = [(EntryType.urination.fill, t("home.summary.voids")), (EntryType.fluid.fill, t("home.summary.fluids"))]
        let _ = days.contains { $0.leaks > 0 } ? legend.append((EntryType.leak.fill, t("home.summary.leaks"))) : ()
        ChartCard(legend: legend) {
            PairChart(
                label: t("a11y.today.weeklyChart"),
                pairs: days.map { day in
                    let date = app.date(day.day)
                    return .init(
                        day: day.day, left: Double(day.visits) / mostVisits, right: day.fluids / mostFluids,
                        label: formats.chartWeekday(date), isCurrent: day.day == days.last?.day, hasLeak: day.leaks > 0,
                        spoken: t("a11y.today.chartDay", [
                            "date": formats.weekdayAndDay(date),
                            "details": spoken(
                                t("a11y.today.voids", count: day.visits),
                                "\(t("home.summary.fluids")) \(t("a11y.today.millilitres", ["amount": formats.number(day.fluids)]))",
                                day.leaks > 0 ? t("a11y.today.leaks", count: day.leaks) : nil
                            ),
                        ])
                    )
                },
                leftColor: EntryType.urination.fill, rightColor: EntryType.fluid.fill
            )
        }
    }
}

/// Daily averages of each week of the last 30 days.
struct MonthChart: View {
    @Environment(AppModel.self) private var app
    let days: [DayTotals]
    let target: Double?

    var body: some View {
        let t = app.texts
        let formats = app.formats
        let weeks = WeekAverages.weeks(of: days, firstWeekday: formats.calendar.firstWeekday)
        let mostVisits = max(weeks.map(\.averageVisits).max() ?? 0, 1)
        let mostFluids = max(target ?? 0, weeks.map(\.averageFluids).max() ?? 0, 1)
        var legend = [(EntryType.urination.fill, t("insights.avgVoids")), (EntryType.fluid.fill, t("insights.avgFluids"))]
        let _ = weeks.contains { $0.leaks > 0 } ? legend.append((EntryType.leak.fill, t("home.summary.leaks"))) : ()
        ChartCard(legend: legend) {
            PairChart(
                label: t("a11y.today.monthlyChart"),
                pairs: weeks.map { week in
                    let isCurrent = week.id == weeks.last?.id
                    return .init(
                        day: week.first, left: week.averageVisits / mostVisits, right: week.averageFluids / mostFluids,
                        label: isCurrent ? t("insights.thisWeek") : label(week), isCurrent: isCurrent, hasLeak: week.leaks > 0,
                        spoken: t("a11y.today.chartWeek", [
                            "start": formats.shortDay(app.date(week.first)), "end": formats.shortDay(app.date(week.last)),
                            "details": spoken(
                                t("a11y.today.avgVoidsPerDay", [
                                    "count": formats.number((week.averageVisits * 10).rounded() / 10),
                                ]),
                                t("a11y.today.avgFluidsPerDay", ["amount": formats.number(week.averageFluids.rounded())]),
                                week.leaks > 0 ? t("a11y.today.leaks", count: week.leaks) : nil
                            ),
                        ])
                    )
                },
                leftColor: EntryType.urination.fill, rightColor: EntryType.fluid.fill,
                widestBar: 24, gap: 4, labelLines: 2
            )
        }
    }

    /// "22–28" over "Dec", or "26–1" over "Oct–Nov".
    private func label(_ week: WeekAverages) -> String {
        let first = app.formats.month(app.date(week.first))
        let last = app.formats.month(app.date(week.last))
        return "\(week.first.day)–\(week.last.day)\n\(first == last ? first : "\(first)–\(last)")"
    }
}

/// Fluid intake and estimated output of the last 7 days, on one scale.
struct BalanceChart: View {
    @Environment(AppModel.self) private var app
    let days: [DayTotals]

    var body: some View {
        let t = app.texts
        let formats = app.formats
        let most = max(days.map { max($0.fluids, $0.output) }.max() ?? 0, 1)
        VStack(spacing: Space.md) {
            AdaptiveRow(spacing: Space.lg) {
                total(t("insights.fluidIntake"), days.map(\.fluids).reduce(0, +), .coral)
                total(t("insights.urinationOutput"), days.map(\.output).reduce(0, +), .teal)
            }
            Text(t("insights.outputEstimateNote"))
                .font(.footnote).foregroundStyle(Color.inkSecondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, Space.sm)
            PairChart(
                label: t("a11y.today.fluidBalanceChart"),
                pairs: days.map { day in
                    let date = app.date(day.day)
                    return .init(
                        day: day.day, left: day.fluids / most, right: day.output / most, label: formats.chartWeekday(date),
                        isCurrent: day.day == days.last?.day,
                        spoken: t("a11y.today.chartDay", [
                            "date": formats.weekdayAndDay(date),
                            "details": t("a11y.today.intakeOutput", [
                                "intake": formats.number(day.fluids), "output": formats.number(day.output),
                            ]),
                        ])
                    )
                },
                leftColor: .coral, rightColor: .teal, height: 120, widestBar: 18, gap: 4, fades: true
            )
        }
        .padding(Space.md)
        .card()
    }

    private func total(_ label: String, _ amount: Double, _ color: Color) -> some View {
        let number = app.formats.number(amount)
        return VStack(spacing: Space.xs) {
            HStack(spacing: Space.xs) {
                Circle().fill(color).frame(width: 8, height: 8)
                Text(label).font(.footnote).foregroundStyle(Color.inkSecondary)
            }
            Text("\(number) ml").font(.headline)
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken(label, app.texts("a11y.today.millilitres", ["amount": number])))
    }
}

extension AppModel {
    /// Midday, to write a day in words.
    func date(_ day: Day) -> Date { day.start(in: formats.calendar).addingTimeInterval(12 * 3_600) }
}
