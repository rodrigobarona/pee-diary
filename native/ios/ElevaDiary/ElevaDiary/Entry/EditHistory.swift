import ElevaCore
import SwiftUI

/// What was changed in an entry, and when. Newest first.
struct EditHistory: View {
    @Environment(AppModel.self) private var app
    let records: [EditRecord]

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(records.reversed().enumerated()), id: \.offset) { index, record in
                if index > 0 { RowSeparator() }
                VStack(alignment: .leading, spacing: Space.xs) {
                    Text("\(app.formats.mediumDate(record.editedAt.date)), \(app.formats.time(record.editedAt.date))")
                        .font(.footnote).foregroundStyle(Color.inkSecondary)
                    ForEach(changes(record), id: \.label) { change in
                        Text("\(change.label): \(change.from) → \(change.to)")
                            .font(.subheadline)
                            .accessibilityLabel(
                                "\(change.label), \(app.texts("detail.changedFrom")) \(change.from) \(app.texts("detail.changedTo")) \(change.to)"
                            )
                    }
                }
                .padding(.horizontal, Space.lg)
                .padding(.vertical, Space.md)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityElement(children: .combine)
            }
        }
        .card()
    }

    private static let labels = [
        ("timestamp", "time.when"), ("volume", "urination.volume"), ("volumeMl", "urination.volumePrecise"),
        ("urgency", "urination.urgency"), ("hadLeak", "detail.leakage"), ("hadPain", "detail.pain"),
        ("drinkType", "fluid.drinkType"), ("amount", "fluid.amount"), ("severity", "leak.severity"),
        ("activity", "history.activity"), ("notes", "urination.notes"),
    ]

    private func changes(_ record: EditRecord) -> [(label: String, from: String, to: String)] {
        Self.labels.compactMap { field, key in
            record.changes[field].map { (app.texts(key), text($0.from, of: field), text($0.to, of: field)) }
        }
    }

    private func text(_ value: JSONValue?, of field: String) -> String {
        let t = app.texts
        switch value {
        case .bool(let value): return t(value ? "common.yes" : "common.no")
        case .number(let value):
            guard field == "urgency" else { return "\(app.formats.number(value)) ml" }
            return Int(exactly: value).flatMap(Urgency.init).map { "\($0.level) · \(t("urgency.\($0.level)"))" } ?? app.formats.number(value)
        case .string(let value):
            switch field {
            case "timestamp":
                return Timestamp(value).map { "\(app.formats.mediumDate($0.date)), \(app.formats.time($0.date))" } ?? value
            case "volume": return VolumeSize(rawValue: value).map { t($0.textKey) } ?? value
            case "drinkType": return DrinkType(rawValue: value) == nil ? value : t("fluid.\(value)")
            case "severity": return LeakSeverity(rawValue: value) == nil ? value : t("leak.\(value)")
            case "activity": return LeakActivity(rawValue: value) == nil ? value : t("leak.activities.\(value)")
            default: return value
            }
        default: return "–"
        }
    }
}
