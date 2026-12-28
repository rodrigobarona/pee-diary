import ElevaCore
import SwiftUI

/// Everything that was logged in the chosen entry, beside the list of a wide
/// window. On a phone a tap opens the entry's form instead.
struct EntryDetail: View {
    @Environment(AppModel.self) private var app
    let entry: DiaryEntry?

    var body: some View {
        if let entry { details(entry) } else { nothingChosen }
    }

    private var nothingChosen: some View {
        VStack(spacing: Space.sm) {
            Image(systemName: "hand.tap").font(.system(size: 36)).foregroundStyle(Color.inkTertiary)
            Text(app.texts("history.noEntrySelected")).font(.headline)
            Text(app.texts("history.noEntrySelectedHint")).font(.subheadline).foregroundStyle(Color.inkSecondary)
        }
        .multilineTextAlignment(.center)
        .padding(Space.xl)
        .frame(maxWidth: 360)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("history-detail-empty")
    }

    private func details(_ entry: DiaryEntry) -> some View {
        let t = app.texts
        let isEdited = !(entry.editHistory ?? []).isEmpty
        return ScrollView {
            VStack(alignment: .leading, spacing: Space.lg) {
                HStack(spacing: Space.md) {
                    IconBadge(symbol: entry.type.symbol, accent: entry.type.accent, size: 48, shape: .tile)
                    VStack(alignment: .leading, spacing: Space.xxs) {
                        Text(t("entry.\(entry.type.rawValue)")).font(.title2.weight(.semibold))
                        Text(
                            "\(app.formats.weekdayAndDay(entry.date).capitalizedFirst), \(app.formats.time(entry.date))"
                                + (isEdited ? " · \(t("common.edited"))" : "")
                        )
                        .font(.subheadline).foregroundStyle(Color.inkSecondary)
                    }
                }
                .accessibilityElement(children: .combine)
                .accessibilityAddTraits(.isHeader)
                VStack(spacing: 0) {
                    let rows = rows(entry.details)
                    ForEach(rows, id: \.label) { row in
                        if row.label != rows.first?.label { RowSeparator() }
                        AdaptiveRow {
                            Text(row.label).foregroundStyle(Color.inkSecondary)
                            Spacer(minLength: 0)
                            Text(row.value).fontWeight(.medium)
                        }
                        .padding(.horizontal, Space.lg)
                        .padding(.vertical, Space.sm)
                        .frame(maxWidth: .infinity, minHeight: Space.touch, alignment: .leading)
                        .accessibilityElement(children: .combine)
                    }
                }
                .card()
                if let notes = entry.notes {
                    VStack(spacing: Space.xs) {
                        SectionTitle(t("urination.notes"))
                        Text(notes)
                            .textSelection(.enabled)
                            .padding(Space.lg)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .card()
                    }
                }
                Button { app.router.present(.edit(entry.id)) } label: {
                    Label(t(entry.type.editTitleKey), systemImage: "pencil")
                        .font(.body.weight(.semibold)).foregroundStyle(Color.teal)
                        .padding(.horizontal, Space.lg)
                        .frame(minHeight: Space.touch)
                        .overlay { Capsule().strokeBorder(Color.teal, lineWidth: 1) }
                        .contentShape(.capsule)
                }
                .buttonStyle(.dim)
                .accessibilityIdentifier("history-detail-edit")
            }
            .padding(Space.lg)
        }
        .id(entry.id)
        .accessibilityIdentifier("history-detail")
    }

    private func rows(_ details: DiaryEntry.Details) -> [(label: String, value: String)] {
        let t = app.texts
        func urgency(_ urgency: Urgency) -> String { "\(urgency.level) · \(t("urgency.\(urgency.level)"))" }
        func yesNo(_ value: Bool) -> String { t(value ? "common.yes" : "common.no") }
        func ml(_ value: Double) -> String { "\(app.formats.number(value)) ml" }
        switch details {
        case .urination(let visit):
            let volume = t(visit.volume.textKey)
            return [
                (t("urination.volume"), visit.volumeMl.map { "\(volume) · \(ml($0))" } ?? volume),
                (t("urination.urgency"), urgency(visit.urgency)),
                (t("detail.leakage"), yesNo(visit.hadLeak)),
                (t("detail.pain"), yesNo(visit.hadPain)),
            ]
        case .fluid(let drink):
            return [
                (t("fluid.drinkType"), t("fluid.\(drink.drinkType.rawValue)")),
                (t("fluid.amount"), ml(drink.amount)),
            ]
        case .leak(let leak):
            return [
                (t("leak.severity"), t("leak.\(leak.severity.rawValue)")),
                (t("leak.urgency"), urgency(leak.urgency)),
            ] + (leak.activity.map { [(t("history.activity"), t("leak.activities.\($0.rawValue)"))] } ?? [])
        }
    }
}

extension EntryType {
    var editTitleKey: String {
        switch self {
        case .urination: "detail.editUrination"
        case .fluid: "detail.editFluid"
        case .leak: "detail.editLeak"
        }
    }
    var addTitleKey: String {
        switch self {
        case .urination: "entry.addUrination"
        case .fluid: "entry.addFluid"
        case .leak: "entry.addLeak"
        }
    }
}
