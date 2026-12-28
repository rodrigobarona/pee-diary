import ElevaCore
import SwiftUI

/// The user's own daily fluid target, if they want one. The app never
/// recommends an amount.
struct GoalsSheet: View {
    static let step = 250.0
    static let range = 500.0...5_000.0

    @Environment(AppModel.self) private var app
    @Environment(\.scenePhase) private var scenePhase
    /// Saved once, when the sheet closes: one change in the history, not one
    /// for each tap.
    @State private var target: Double?
    @State private var showsHistory = false

    var body: some View {
        let t = app.texts
        ScrollView {
            SheetColumn(title: t("goals.title"), subtitle: t("goals.description")) {
                VStack(spacing: Space.lg) {
                    HStack(spacing: Space.md) {
                        IconBadge(symbol: EntryType.fluid.symbol, accent: EntryType.fluid.accent, size: 44)
                        VStack(alignment: .leading, spacing: Space.xxs) {
                            Text(t("goals.fluidTarget")).font(.headline)
                            Text(t("goals.fluidDescription")).font(.footnote).foregroundStyle(Color.inkSecondary)
                        }
                        Spacer(minLength: 0)
                    }
                    .accessibilityElement(children: .combine)
                    if let target { stepper(target) } else { noTarget }
                }
                .padding(Space.lg)
                .card()
                HStack(alignment: .firstTextBaseline, spacing: Space.sm) {
                    Image(systemName: "info.circle").accessibilityHidden(true)
                    Text(t("goals.targetsInfo"))
                    Spacer(minLength: 0)
                }
                .font(.footnote)
                .foregroundStyle(Color.inkSecondary)
                .padding(.horizontal, Space.lg)
                history
            }
        }
        .onAppear { target = app.store.settings.goals.fluidTarget }
        .onDisappear(perform: save)
        .onChange(of: scenePhase) { _, phase in if phase == .background { save() } }
        .presentationDetents([.fraction(0.85), .large])
        .presentationDragIndicator(.visible)
        .presentationBackground(Color.screen)
        .accessibilityIdentifier("goals-scroll")
    }

    private func save() {
        if target != app.store.settings.goals.fluidTarget { app.store.setFluidTarget(target) }
    }

    /// Where the stepper starts: the user's own average of the last 7 days
    /// with drinks, or 1500 ml. A place to start from, not advice.
    static func start(for days: [DayTotals]) -> Double {
        let fluids = days.map(\.fluids).filter { $0 > 0 }
        guard !fluids.isEmpty else { return 1_500 }
        let average = fluids.reduce(0, +) / Double(fluids.count)
        return min(max((average / step).rounded() * step, range.lowerBound), range.upperBound)
    }

    private var noTarget: some View {
        VStack(spacing: Space.md) {
            Text(app.texts("goals.noTargetDescription"))
                .font(.subheadline)
                .foregroundStyle(Color.inkSecondary)
                .multilineTextAlignment(.center)
            Button {
                Haptics.selection()
                let store = app.store
                target = Self.start(for: DayTotals.days(
                    7, endingOn: store.today, entries: store.entriesByDay, calendar: store.calendar
                ))
            } label: {
                Text(app.texts("goals.setTarget"))
                    .font(.headline).foregroundStyle(Color.teal)
                    .padding(.horizontal, Space.xl)
                    .frame(minHeight: Space.touch)
                    .background(Color.tealSubtle, in: .capsule)
            }
            .buttonStyle(.dim)
            .accessibilityIdentifier("goals-set-target")
        }
        .frame(maxWidth: .infinity)
    }

    private func stepper(_ target: Double) -> some View {
        let t = app.texts
        let step = app.formats.number(Self.step)
        return VStack(spacing: Space.sm) {
            HStack {
                StepButton(symbol: "minus", label: t("a11y.settings.decreaseBy", ["amount": step])) { change(-Self.step) }
                    .disabled(target <= Self.range.lowerBound)
                Spacer(minLength: Space.sm)
                HStack(alignment: .firstTextBaseline, spacing: Space.xs) {
                    Text(app.formats.number(target))
                        .font(.largeTitle.weight(.semibold))
                        .contentTransition(.numericText(value: target))
                    Text("ml").foregroundStyle(Color.inkSecondary)
                }
                .lineLimit(1)
                .minimumScaleFactor(0.5)
                .accessibilityElement()
                .accessibilityLabel(t("goals.fluidDescription"))
                .accessibilityValue(t("a11y.settings.millilitres", ["value": app.formats.number(target)]))
                .accessibilityAdjustableAction { direction in
                    switch direction {
                    case .increment: change(Self.step)
                    case .decrement: change(-Self.step)
                    @unknown default: break
                    }
                }
                .accessibilityIdentifier("goals-target")
                Spacer(minLength: Space.sm)
                StepButton(symbol: "plus", label: t("a11y.settings.increaseBy", ["amount": step])) { change(Self.step) }
                    .disabled(target >= Self.range.upperBound)
            }
            Button {
                Haptics.selection()
                self.target = nil
            } label: {
                Text(t("goals.removeTarget"))
                    .font(.subheadline).foregroundStyle(Color.inkSecondary)
                    .padding(.horizontal, Space.lg)
                    .frame(minHeight: Space.touch)
                    .contentShape(.rect)
            }
            .buttonStyle(.dim)
            .accessibilityIdentifier("goals-remove-target")
        }
    }

    private func change(_ step: Double) {
        guard let target else { return }
        let new = min(max(target + step, Self.range.lowerBound), Self.range.upperBound)
        guard new != target else { return }
        Haptics.selection()
        withAnimation(.snappy) { self.target = new }
    }

    private var history: some View {
        let t = app.texts
        let changes = Array(app.store.settings.goalHistory.reversed().enumerated())
        return VStack(spacing: 0) {
            Button { withAnimation(.easeInOut(duration: 0.2)) { showsHistory.toggle() } } label: {
                HStack(spacing: Space.md) {
                    Image(systemName: "clock.arrow.circlepath")
                    Text(t("goals.history")).fontWeight(.medium)
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.down").font(.footnote.weight(.semibold))
                        .rotationEffect(.degrees(showsHistory ? 180 : 0))
                }
                .foregroundStyle(Color.inkSecondary)
                .padding(.horizontal, Space.lg)
                .frame(minHeight: 48)
            }
            .buttonStyle(.row)
            .disclosure(t("goals.history"), isOpen: $showsHistory)
            .accessibilityIdentifier("goals-history")
            if showsHistory {
                RowSeparator(inset: 0)
                if changes.isEmpty {
                    Text(t("goals.historyEmpty"))
                        .font(.subheadline).foregroundStyle(Color.inkSecondary).padding(Space.lg)
                }
                ForEach(changes, id: \.offset) { index, change in
                    if index > 0 { RowSeparator() }
                    row(change)
                }
            }
        }
        .card()
    }

    private func row(_ change: GoalChange) -> some View {
        let date = change.changedAt.date
        let when = "\(app.formats.mediumDate(date)), \(app.formats.time(date))"
        func text(_ target: Double?) -> String {
            target.map { "\(app.formats.number($0)) ml" } ?? app.texts("goals.noTarget")
        }
        return VStack(alignment: .leading, spacing: Space.xxs) {
            Text(when).font(.footnote).foregroundStyle(Color.inkSecondary)
            Text("\(text(change.from)) → \(text(change.to))").font(.subheadline)
        }
        .padding(.horizontal, Space.lg)
        .padding(.vertical, Space.md)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(app.texts("a11y.settings.goalChange", ["date": when, "from": text(change.from), "to": text(change.to)]))
    }
}
