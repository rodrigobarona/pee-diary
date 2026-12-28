import SwiftUI

/// Joins the parts of a spoken label, without the empty ones.
func spoken(_ parts: String?...) -> String {
    parts.compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", ")
}

/// An icon on its tint. It keeps its size: the text beside it says the same.
struct IconBadge: View {
    enum Shape { case circle, tile }
    let symbol: String
    var accent = Accent.teal
    var size: CGFloat = 32
    var shape = Shape.circle

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: size * 0.5, weight: .medium))
            .foregroundStyle(accent.color)
            .frame(width: size, height: size)
            .background(accent.container, in: shape == .circle ? AnyShape(.circle) : AnyShape(.rect(cornerRadius: size / 4)))
            .accessibilityHidden(true)
    }
}

/// The header of a group in a grouped list.
struct SectionTitle: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .textCase(.uppercase)
            .font(.footnote)
            .foregroundStyle(Color.inkSecondary)
            .padding(.leading, Space.lg)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityAddTraits(.isHeader)
    }
}

/// A hairline between the rows of a card, from where the text starts.
struct RowSeparator: View {
    var inset: CGFloat = Space.lg
    @Environment(\.pixelLength) private var pixel
    var body: some View {
        Color(uiColor: .separator).frame(height: pixel).padding(.leading, inset).accessibilityHidden(true)
    }
}

/// A row that turns grey while it is pressed, as in a system list.
struct RowButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(.rect)
            .background(configuration.isPressed ? Color.pressed : .clear)
    }
}

/// A card or control that dims while it is pressed.
struct DimButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var isEnabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(!isEnabled ? 0.4 : configuration.isPressed ? 0.55 : 1)
            .animation(configuration.isPressed ? nil : .easeOut(duration: 0.2), value: configuration.isPressed)
    }
}

extension ButtonStyle where Self == RowButtonStyle { static var row: RowButtonStyle { RowButtonStyle() } }
extension ButtonStyle where Self == DimButtonStyle { static var dim: DimButtonStyle { DimButtonStyle() } }

/// The main button of a screen.
struct FilledButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var isEnabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .foregroundStyle(.white)
            .multilineTextAlignment(.center)
            .padding(.horizontal, Space.xl)
            .padding(.vertical, Space.md)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(Color.teal, in: .rect(cornerRadius: Radius.card))
            .opacity(!isEnabled ? 0.5 : configuration.isPressed ? 0.7 : 1)
    }
}
extension ButtonStyle where Self == FilledButtonStyle { static var filled: FilledButtonStyle { FilledButtonStyle() } }

/// A teal text button with an icon, in the middle of its line.
struct LinkButton: View {
    let text: String
    let symbol: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label(text, systemImage: symbol)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Color.teal)
                .padding(.horizontal, Space.md)
                .frame(minHeight: Space.touch)
                .contentShape(.capsule)
        }
        .buttonStyle(.dim)
        .frame(maxWidth: .infinity)
    }
}

/// A link that shows or hides what is under it.
struct DisclosureLink: View {
    let text: String
    @Binding var isOpen: Bool
    var body: some View {
        LinkButton(text: text, symbol: isOpen ? "chevron.up" : "chevron.down") { isOpen.toggle() }
            .disclosure(text, isOpen: $isOpen)
    }
}

extension View {
    /// For a button that shows or hides content: VoiceOver says whether it is
    /// expanded, as for the system's own.
    func disclosure(_ label: String, isOpen: Binding<Bool>) -> some View {
        accessibilityRepresentation {
            DisclosureGroup(label, isExpanded: isOpen) { EmptyView() }
        }
    }
}

/// Two items in a row, or one over the other when the text is large.
struct AdaptiveRow<Content: View>: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    var spacing: CGFloat = Space.sm
    @ViewBuilder let content: Content

    var body: some View {
        let isStacked = typeSize > .xxLarge
        let layout = isStacked
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: spacing))
            : AnyLayout(HStackLayout(spacing: spacing))
        layout { content }.frame(maxWidth: isStacked ? .infinity : nil, alignment: .leading)
    }
}

/// Items on as many lines as they need.
nonisolated struct FlowLayout: Layout {
    var spacing: CGFloat = Space.sm
    var alignment = HorizontalAlignment.leading

    private struct Line {
        var items: [(index: Int, size: CGSize)] = []
        var width: CGFloat = 0
        var height: CGFloat = 0
    }

    private func lines(_ width: CGFloat, _ subviews: Subviews) -> [Line] {
        var lines = [Line()]
        for (index, subview) in subviews.enumerated() {
            let ideal = subview.sizeThatFits(.unspecified)
            // One long item wraps its text instead of leaving the screen
            let size = ideal.width > width ? subview.sizeThatFits(ProposedViewSize(width: width, height: nil)) : ideal
            if !lines[lines.count - 1].items.isEmpty, lines[lines.count - 1].width + spacing + size.width > width {
                lines.append(Line())
            }
            var line = lines[lines.count - 1]
            line.width += (line.items.isEmpty ? 0 : spacing) + size.width
            line.height = max(line.height, size.height)
            line.items.append((index, size))
            lines[lines.count - 1] = line
        }
        return lines
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let lines = lines(proposal.width ?? .infinity, subviews)
        let height = lines.map(\.height).reduce(0, +) + spacing * CGFloat(max(lines.count - 1, 0))
        return CGSize(width: proposal.width ?? lines.map(\.width).max() ?? 0, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for line in lines(bounds.width, subviews) {
            var x = alignment == .center ? bounds.midX - line.width / 2 : bounds.minX
            for item in line.items {
                subviews[item.index].place(
                    at: CGPoint(x: x, y: y + (line.height - item.size.height) / 2), proposal: ProposedViewSize(item.size)
                )
                x += item.size.width + spacing
            }
            y += line.height + spacing
        }
    }
}
