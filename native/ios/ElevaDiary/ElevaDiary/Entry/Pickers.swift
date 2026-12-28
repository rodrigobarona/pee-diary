import ElevaCore
import SwiftUI

/// Three tiles to choose from, or three rows when the text is large.
struct ChoiceTiles<Value: Hashable>: View {
    struct Option {
        let title: String
        let detail: String
        let spokenDetail: String
        let symbol: String
        var symbolSize: CGFloat = 24
    }
    @Environment(\.dynamicTypeSize) private var typeSize
    let label: String
    let options: [Value]
    @Binding var selection: Value
    let option: (Value) -> Option

    var body: some View {
        let isLarge = typeSize > .xxLarge
        let layout = isLarge ? AnyLayout(VStackLayout(spacing: Space.sm)) : AnyLayout(EqualHeightRow(spacing: Space.sm))
        layout {
            ForEach(options, id: \.self) { value in
                tile(option(value), isSelected: value == selection, isRow: isLarge) {
                    if value != selection { Haptics.selection() }
                    selection = value
                }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(label)
    }

    private func tile(_ option: Option, isSelected: Bool, isRow: Bool, select: @escaping () -> Void) -> some View {
        let layout = isRow ? AnyLayout(HStackLayout(spacing: Space.md)) : AnyLayout(VStackLayout(spacing: Space.xs))
        return Button(action: select) {
            layout {
                Image(systemName: option.symbol)
                    .font(.system(size: option.symbolSize))
                    .foregroundStyle(Color.teal)
                    .frame(width: 36, height: 36)
                VStack(alignment: isRow ? .leading : .center, spacing: Space.xxs) {
                    Text(option.title).font(.subheadline.weight(.semibold))
                    Text(option.detail).font(.footnote).foregroundStyle(isSelected ? Color.ink : .inkSecondary)
                }
            }
            .foregroundStyle(isSelected ? Color.tealDark : .ink)
            .multilineTextAlignment(isRow ? .leading : .center)
            .padding(.horizontal, Space.sm)
            .padding(.vertical, Space.md)
            .frame(maxWidth: .infinity, maxHeight: isRow ? nil : .infinity, alignment: isRow ? .leading : .top)
            .optionTile(selected: isSelected)
        }
        .buttonStyle(.dim)
        .accessibilityLabel(spoken(option.title, option.spokenDetail))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

struct DrinkPicker: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dynamicTypeSize) private var typeSize
    @Binding var selection: DrinkType

    var body: some View {
        let isRow = typeSize.isAccessibilitySize
        let layout = isRow ? AnyLayout(HStackLayout(spacing: Space.md)) : AnyLayout(VStackLayout(spacing: Space.sm))
        // Columns that share the six drinks evenly
        let columns = isRow ? 1 : typeSize > .xxLarge ? 2 : 3
        LazyVGrid(columns: Array(repeating: GridItem(spacing: Space.sm), count: columns), spacing: Space.sm) {
            ForEach(DrinkType.allCases, id: \.self) { drink in
                let isSelected = drink == selection
                Button {
                    if !isSelected { Haptics.selection() }
                    selection = drink
                } label: {
                    layout {
                        IconBadge(symbol: drink.symbol, accent: drink.accent, size: 40)
                        Text(app.texts("fluid.\(drink.rawValue)"))
                            .font(.subheadline.weight(isSelected ? .semibold : .medium))
                            .foregroundStyle(isSelected ? Color.tealDark : .ink)
                    }
                    .padding(.vertical, Space.md)
                    .padding(.horizontal, isRow ? Space.md : Space.xs)
                    .frame(maxWidth: .infinity, alignment: isRow ? .leading : .center)
                    .optionTile(selected: isSelected)
                }
                .buttonStyle(.dim)
                .accessibilityLabel(app.texts("fluid.\(drink.rawValue)"))
                .accessibilityAddTraits(isSelected ? .isSelected : [])
                .accessibilityIdentifier("drink-\(drink.rawValue)")
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(app.texts("fluid.drinkType"))
    }
}

/// − and + around the amount, and the amounts people drink most.
struct AmountPicker: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dynamicTypeSize) private var typeSize
    @Binding var draft: EntryDraft

    private var amount: Double { Double(draft.amount) ?? 0 }

    var body: some View {
        let t = app.texts
        let step = EntryDraft.amountStep
        VStack(spacing: Space.md) {
            HStack {
                StepButton(symbol: "minus", label: t("a11y.forms.decreaseAmount", ["step": "\(step)"])) { change(-step) }
                    .disabled(amount <= Double(step))
                Spacer(minLength: Space.sm)
                VStack(spacing: Space.xs) {
                    IconBadge(symbol: draft.drink.symbol, accent: draft.drink.accent, size: 48)
                    HStack(alignment: .firstTextBaseline, spacing: Space.xs) {
                        Text(app.formats.number(amount))
                            .font(.largeTitle.weight(.semibold))
                            .contentTransition(.numericText(value: amount))
                        Text("ml").foregroundStyle(Color.inkSecondary)
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.5)
                }
                .accessibilityElement()
                .accessibilityLabel(t("fluid.amount"))
                .accessibilityValue(t("a11y.forms.amountValue", ["amount": app.formats.number(amount)]))
                .accessibilityAdjustableAction { direction in
                    switch direction {
                    case .increment: change(step)
                    case .decrement: change(-step)
                    @unknown default: break
                    }
                }
                .accessibilityIdentifier("form-amount")
                Spacer(minLength: Space.sm)
                StepButton(symbol: "plus", label: t("a11y.forms.increaseAmount", ["step": "\(step)"])) { change(step) }
            }
            .padding(Space.lg)
            .card()
            // On one line, except when the text is large
            let layout = typeSize > .xLarge
                ? AnyLayout(FlowLayout(spacing: Space.sm, alignment: .center)) : AnyLayout(EqualHeightRow(spacing: 6))
            layout {
                ForEach(EntryDraft.commonAmounts, id: \.self) { common in
                    let isSelected = draft.amount == String(common)
                    Button {
                        if !isSelected { Haptics.selection() }
                        withAnimation(.snappy) { draft.amount = String(common) }
                    } label: {
                        Text("\(app.formats.number(common)) ml")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(isSelected ? Color.tealDark : .ink)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                            .padding(.horizontal, typeSize > .xLarge ? Space.lg : Space.xs)
                            .frame(maxWidth: typeSize > .xLarge ? nil : .infinity, minHeight: Space.touch)
                            .optionTile(selected: isSelected, in: .capsule)
                    }
                    .buttonStyle(.dim)
                    .accessibilityLabel(t("a11y.forms.amountValue", ["amount": app.formats.number(common)]))
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                }
            }
            .accessibilityElement(children: .contain)
            .accessibilityLabel(t("a11y.forms.quickAmounts"))
        }
    }

    private func change(_ step: Int) {
        let before = draft.amount
        withAnimation(.snappy) { draft.changeAmount(by: step) }
        if draft.amount != before { Haptics.selection() }
    }
}

/// The round − or + of a stepper.
struct StepButton: View {
    let symbol: String
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(Color.teal)
                .frame(width: 48, height: 48)
                .background(Color.tealSubtle, in: .circle)
                .contentShape(.circle)
        }
        .buttonStyle(.dim)
        .buttonRepeatBehavior(.enabled)
        .accessibilityLabel(label)
    }
}

/// From 1 to 5, all in one colour: a higher number is not worse. VoiceOver has
/// one control that goes up and down.
struct UrgencyScale: View {
    @Environment(AppModel.self) private var app
    let label: String
    @Binding var selection: Urgency

    var body: some View {
        let t = app.texts
        VStack(spacing: Space.sm) {
            HStack(spacing: Space.sm) {
                ForEach(Urgency.allCases) { urgency in
                    let isSelected = urgency == selection
                    Button { select(urgency) } label: {
                        Text(app.formats.number(urgency.level))
                            .font(.title3.weight(.semibold))
                            .foregroundStyle(isSelected ? Color.white : .teal)
                            .frame(maxWidth: .infinity, minHeight: 52)
                            .background(isSelected ? Color.teal : .tealSubtle, in: .rect(cornerRadius: Radius.card))
                            .contentShape(.rect)
                    }
                    .buttonStyle(.dim)
                    .accessibilityIdentifier("urgency-\(urgency.level)")
                }
            }
            .dynamicTypeSize(...DynamicTypeSize.accessibility1)
            Text(t("urgency.\(selection.level)")).font(.subheadline.weight(.medium)).foregroundStyle(Color.inkSecondary)
        }
        .frame(maxWidth: .infinity)
        .padding(Space.md)
        .card()
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(spoken(
            t("a11y.forms.urgencyValue", ["value": "\(selection.level)"]), t("urgency.\(selection.level)")
        ))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: Urgency(selection.level + 1).map(select)
            case .decrement: Urgency(selection.level - 1).map(select)
            @unknown default: break
            }
        }
        .accessibilityIdentifier("form-urgency")
    }

    private func select(_ urgency: Urgency) {
        if urgency != selection { Haptics.selection() }
        selection = urgency
    }
}

/// What the user was doing. Optional: a second tap takes it back.
struct ActivityPicker: View {
    @Environment(AppModel.self) private var app
    @Binding var selection: LeakActivity?

    var body: some View {
        FlowLayout(spacing: Space.sm) {
            ForEach(LeakActivity.allCases, id: \.self) { activity in
                let isSelected = activity == selection
                Button {
                    Haptics.selection()
                    selection = isSelected ? nil : activity
                } label: {
                    HStack(spacing: Space.sm) {
                        Image(systemName: activity.symbol).font(.subheadline).foregroundStyle(Color.teal)
                        Text(app.texts("leak.activities.\(activity.rawValue)")).font(.subheadline.weight(.medium))
                    }
                    .foregroundStyle(isSelected ? Color.tealDark : .ink)
                    .padding(.horizontal, Space.md)
                    .frame(minHeight: Space.touch)
                    .optionTile(selected: isSelected, in: .capsule)
                }
                .buttonStyle(.dim)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
                .accessibilityIdentifier("activity-\(activity.rawValue)")
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(app.texts("leak.activity"))
    }
}
