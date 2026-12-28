import ElevaCore
import SwiftUI

/// One entry on the day's line: its time, a dot, and a card that opens it.
struct TimelineRow: View {
    @Environment(AppModel.self) private var app
    @ScaledMetric(relativeTo: .footnote) private var textScale = 1.0
    let entry: DiaryEntry
    let isFirst: Bool
    let isLast: Bool
    let isChosen: Bool
    /// The details show beside the list: no arrow that promises a new screen.
    let isWide: Bool
    let open: () -> Void

    var body: some View {
        let time = app.formats.time(entry.date)
        if textScale > 1.35 {
            VStack(alignment: .leading, spacing: Space.xs) {
                Text(time).font(.footnote.weight(.medium)).foregroundStyle(Color.inkSecondary).accessibilityHidden(true)
                card(time)
            }
            .padding(.horizontal, Space.lg)
            .padding(.bottom, Space.md)
        } else {
            HStack(spacing: Space.sm) {
                HStack(spacing: Space.sm) {
                    Text(time)
                        .font(.footnote.weight(.medium)).monospacedDigit()
                        .foregroundStyle(Color.inkSecondary)
                        .lineLimit(1).minimumScaleFactor(0.8)
                        .frame(width: timeWidth, alignment: .trailing)
                    track
                }
                .accessibilityHidden(true)
                card(time).padding(.bottom, Space.sm)
            }
            .padding(.trailing, Space.lg)
        }
    }

    /// Wide enough for "12:30 AM", and for Spanish "12:30 p. m.".
    private var timeWidth: CGFloat {
        (app.formats.time(Date(timeIntervalSince1970: 1_800)).count > 8 ? 78 : 58) * max(1, textScale)
    }

    private var track: some View {
        VStack(spacing: 0) {
            Rectangle().fill(isFirst ? .clear : Color.chevron.opacity(0.35)).frame(width: 2)
            Circle().fill(entry.type.accent.color).frame(width: 10, height: 10)
            Rectangle().fill(isLast ? .clear : Color.chevron.opacity(0.35)).frame(width: 2)
        }
        .frame(width: 10)
    }

    private func card(_ time: String) -> some View {
        let isEdited = !(entry.editHistory ?? []).isEmpty
        return Button(action: open) {
            VStack(alignment: .leading, spacing: Space.sm) {
                HStack(spacing: Space.md) {
                    IconBadge(symbol: entry.type.symbol, accent: entry.type.accent, size: 36, shape: .tile)
                    VStack(alignment: .leading, spacing: Space.xxs) {
                        Text(app.texts("entry.\(entry.type.rawValue)")).font(.subheadline.weight(.semibold))
                        details
                    }
                    Spacer(minLength: 0)
                    if isEdited { Image(systemName: "pencil").font(.footnote).foregroundStyle(Color.inkTertiary) }
                    if !isWide {
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Color.chevron)
                    }
                }
                if let notes = entry.notes {
                    RowSeparator(inset: 0)
                    HStack(spacing: Space.xs) {
                        Image(systemName: "note.text").font(.caption)
                        Text(notes).font(.footnote).lineLimit(1)
                    }
                    .foregroundStyle(Color.inkSecondary)
                }
            }
            .multilineTextAlignment(.leading)
            .padding(Space.md)
            .background(isChosen ? Color.tealSubtle : .surface)
            .clipShape(.rect(cornerRadius: Radius.card))
            .overlay {
                if isChosen { RoundedRectangle(cornerRadius: Radius.card).strokeBorder(Color.teal, lineWidth: 2) }
            }
        }
        .buttonStyle(.dim)
        .accessibilityLabel(spoken(
            app.texts("entry.\(entry.type.rawValue)"), time, spokenDetails,
            entry.notes.map { app.texts("a11y.history.note", ["notes": $0]) },
            isEdited ? app.texts("common.edited") : nil
        ))
        .accessibilityAddTraits(isChosen ? .isSelected : [])
        .accessibilityIdentifier("entry-\(entry.id)")
    }

    private var details: some View {
        let t = app.texts
        return Group {
            switch entry.details {
            case .urination(let visit):
                HStack(spacing: Space.xs) {
                    Text("\(t(visit.volume.textKey)) · \(urgency(visit.urgency))")
                    if visit.hadLeak {
                        Image(systemName: EntryType.leak.symbol).foregroundStyle(EntryType.leak.accent.color)
                    }
                }
            case .fluid(let drink):
                Text("\(t("fluid.\(drink.drinkType.rawValue)")) · ")
                    + Text("\(app.formats.number(drink.amount)) ml").fontWeight(.semibold).foregroundStyle(Color.ink)
            case .leak(let leak):
                Text("\(t("leak.\(leak.severity.rawValue)")) · \(urgency(leak.urgency))")
            }
        }
        .font(.footnote)
        .foregroundStyle(Color.inkSecondary)
    }

    private func urgency(_ urgency: Urgency) -> String {
        app.texts("a11y.history.urgencyShort", ["value": "\(urgency.level)"])
    }

    private var spokenDetails: String {
        let t = app.texts
        func urgency(_ urgency: Urgency) -> String {
            t("a11y.history.urgencyOfFive", ["value": "\(urgency.level)", "description": t("urgency.\(urgency.level)")])
        }
        switch entry.details {
        case .urination(let visit):
            return spoken(t(visit.volume.textKey), urgency(visit.urgency), visit.hadLeak ? t("a11y.history.withLeak") : nil)
        case .fluid(let drink):
            return spoken(
                t("fluid.\(drink.drinkType.rawValue)"),
                t("a11y.history.millilitres", count: Int(drink.amount.rounded()), shown: app.formats.number(drink.amount))
            )
        case .leak(let leak):
            return spoken(t("leak.\(leak.severity.rawValue)"), urgency(leak.urgency))
        }
    }
}

extension VolumeSize {
    var textKey: String {
        switch self {
        case .small: "urination.volumeSmall"
        case .medium: "urination.volumeMedium"
        case .large: "urination.volumeLarge"
        }
    }
}
