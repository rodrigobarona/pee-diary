import SwiftUI

/// The size of the app's window. Layouts follow it, never the device or its
/// orientation: an iPhone that unfolds changes from one to the other.
nonisolated struct WindowSize: Equatable {
    var width: CGFloat = 0
    var height: CGFloat = 0

    /// Phones and closed foldables, also on their side.
    var isCompact: Bool { width < 600 || height < 480 }
    /// Wide enough to think about two panes.
    var isExpanded: Bool { width >= 840 && !isCompact }
    /// Too short to keep anything fixed above a list.
    var isShort: Bool { height < 480 }

    static let railWidth: CGFloat = 80

    /// Whether two panes side by side both keep a usable width at this text
    /// size.
    static func fitsTwoPanes(_ width: CGFloat, textScale: CGFloat, narrowest: CGFloat) -> Bool {
        width - Space.xl >= narrowest * max(1, textScale) * 2
    }
}

extension EnvironmentValues {
    @Entry var window = WindowSize()
}
