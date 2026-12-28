import SwiftUI

/// The colours of the brand and of the three kinds of entry, for the light
/// appearance the app is made for. Text and icons that carry meaning reach
/// 4.5:1 and 3:1 on every background they are used on. Colours mark the kind
/// of entry only: never whether a value is good or bad.
extension Color {
    init(hex: UInt32) {
        self.init(
            .sRGB, red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255, blue: Double(hex & 0xFF) / 255
        )
    }

    /// With a stronger colour for Increase Contrast.
    init(hex: UInt32, highContrast: UInt32) {
        let normal = UIColor(Color(hex: hex))
        let strong = UIColor(Color(hex: highContrast))
        self.init(uiColor: UIColor { $0.accessibilityContrast == .high ? strong : normal })
    }

    static let teal = Color(hex: 0x006D77)
    static let tealDark = Color(hex: 0x004D54)
    /// Behind a selected option.
    static let tealContainer = Color(hex: 0xCDE8EA)
    /// Behind an icon or an option that is not selected.
    static let tealSubtle = Color(hex: 0xE6F2F3)
    /// Behind today in the charts.
    static let aqua = Color(hex: 0xE0FBFC)
    /// A fill only: too light for text.
    static let coral = Color(hex: 0xE29578)
    /// Around a coral bar, 3.6:1 on white.
    static let coralOutline = Color(hex: 0xC06F4E)

    static let screen = Color(hex: 0xF2F2F7)
    static let surface = Color.white
    static let muted = Color(hex: 0xF3F4F6)
    static let pressed = Color(hex: 0xE5E5EA)

    static let ink = Color(hex: 0x111827)
    static let inkSecondary = Color(hex: 0x4B5563, highContrast: 0x374151)
    static let inkTertiary = Color(hex: 0x5C6370, highContrast: 0x374151)
    static let placeholder = Color(hex: 0x6B7280, highContrast: 0x4B5563)

    static let line = Color(hex: 0xE5E7EB, highContrast: 0x6F7979)
    static let outline = Color(hex: 0xE2E8F0, highContrast: 0x6F7979)
    static let chevron = Color(hex: 0x8E8E93, highContrast: 0x4B5563)
    static let destructive = Color(hex: 0xD70015)
}

/// An animation that moves things a long way. None with Reduce Motion.
@MainActor func withMotion(_ change: () -> Void) {
    withAnimation(UIAccessibility.isReduceMotionEnabled ? nil : .default, change)
}

/// An icon's colour and the tint behind it.
struct Accent {
    let color: Color
    let container: Color

    static let teal = Accent(color: .teal, container: .tealSubtle)
    static let coral = Accent(color: Color(hex: 0x9A4A2C), container: Color(hex: 0xFFDDD2))
    static let red = Accent(color: Color(hex: 0xBE123C), container: Color(hex: 0xFEE2E2))
    static let amber = Accent(color: Color(hex: 0x92400E), container: Color(hex: 0xFEF3C7))
    static let indigo = Accent(color: Color(hex: 0x4F46E5), container: Color(hex: 0xEEF2FF))
    static let violet = Accent(color: Color(hex: 0x7C3AED), container: Color(hex: 0xEDE9FE))
    static let sky = Accent(color: Color(hex: 0x0369A1), container: Color(hex: 0xE0F2FE))
    static let green = Accent(color: Color(hex: 0x047857), container: Color(hex: 0xD1FAE5))
    static let orange = Accent(color: Color(hex: 0xC2410C), container: Color(hex: 0xFFEDD5))
    static let gray = Accent(color: .inkSecondary, container: .muted)
}

/// A 4-point grid.
nonisolated enum Space {
    static let xxs: CGFloat = 2
    static let xs: CGFloat = 4
    static let sm: CGFloat = 8
    static let md: CGFloat = 12
    static let lg: CGFloat = 16
    static let xl: CGFloat = 24
    static let xxl: CGFloat = 32
    /// The smallest side of anything that can be tapped.
    static let touch: CGFloat = 44
}

nonisolated enum Radius {
    static let tile: CGFloat = 8
    static let card: CGFloat = 12
}

/// The widest a column of content grows, so lines stay readable.
nonisolated enum ContentWidth {
    static let reading: CGFloat = 600
    static let page: CGFloat = 680
    static let twoPanes: CGFloat = 1040
}

extension View {
    /// A white card on the grouped background, without a shadow.
    func card() -> some View {
        background(Color.surface).clipShape(.rect(cornerRadius: Radius.card))
    }

    /// A column in the middle of a wide window.
    func column(_ width: CGFloat) -> some View {
        frame(maxWidth: width).frame(maxWidth: .infinity)
    }

    /// The one look of a selected option in every picker: teal, never the
    /// colour of the kind of entry. The border is always there, so nothing
    /// moves.
    func optionTile(selected: Bool, in shape: some InsettableShape = .rect(cornerRadius: Radius.card)) -> some View {
        background(selected ? Color.tealContainer : .surface, in: shape)
            .overlay { shape.strokeBorder(selected ? Color.teal : .outline, lineWidth: 2) }
            .contentShape(shape)
    }
}
