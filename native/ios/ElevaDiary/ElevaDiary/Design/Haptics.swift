import UIKit

/// One meaning each. Nothing plays for navigation or for opening a sheet.
enum Haptics {
    /// A value changed in a picker, a scale or a switch.
    static func selection() { UISelectionFeedbackGenerator().selectionChanged() }
    /// Something was saved.
    static func success() { UINotificationFeedbackGenerator().notificationOccurred(.success) }
    /// Something was deleted.
    static func warning() { UINotificationFeedbackGenerator().notificationOccurred(.warning) }
}
