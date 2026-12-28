import SwiftUI
import UIKit

/// The scrolling column of a sheet: a centred title and a line under it, then
/// the content.
struct SheetColumn<Content: View>: View {
    let title: String
    var subtitle: String?
    @ViewBuilder let content: Content

    var body: some View {
        VStack(spacing: Space.lg) {
            VStack(spacing: Space.xs) {
                Text(title).font(.title3.weight(.semibold)).accessibilityAddTraits(.isHeader)
                if let subtitle {
                    Text(subtitle).font(.subheadline).foregroundStyle(Color.inkSecondary)
                }
            }
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            content
        }
        .padding(.horizontal, Space.lg)
        .padding(.top, 28)
        .padding(.bottom, Space.lg)
        .column(ContentWidth.reading)
    }
}

extension View {
    /// A sheet as tall as its content. It scrolls when the text is so large
    /// that it does not fit the screen.
    func fittedSheet() -> some View { modifier(FittedSheet()) }

    /// Calls `action` when the user tries to swipe the sheet away while that
    /// is not allowed.
    func onDismissAttempt(isBlocked: Bool, perform action: @escaping () -> Void) -> some View {
        interactiveDismissDisabled(isBlocked).background(DismissAttemptReader(action: action))
    }
}

private struct FittedSheet: ViewModifier {
    @State private var height: CGFloat = 320
    func body(content: Content) -> some View {
        ScrollView {
            content.onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        }
        .scrollBounceBehavior(.basedOnSize)
        .presentationDetents([.height(height)])
        .presentationDragIndicator(.visible)
        .presentationBackground(Color.screen)
    }
}

/// SwiftUI does not say when a swipe was refused, UIKit does. Everything else
/// still goes to SwiftUI's own delegate.
private struct DismissAttemptReader: UIViewControllerRepresentable {
    let action: () -> Void

    func makeUIViewController(context: Context) -> Reader { Reader() }
    func updateUIViewController(_ reader: Reader, context: Context) { reader.forwarder.action = action }

    final class Reader: UIViewController {
        let forwarder = Forwarder()

        override func didMove(toParent parent: UIViewController?) {
            super.didMove(toParent: parent)
            install()
        }
        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            install()
        }

        private func install() {
            var controller: UIViewController = self
            while let parent = controller.parent { controller = parent }
            guard let presentation = controller.presentationController, presentation.delegate !== forwarder else { return }
            forwarder.original = presentation.delegate
            presentation.delegate = forwarder
        }
    }

    final class Forwarder: NSObject, UIAdaptivePresentationControllerDelegate {
        var action: () -> Void = {}
        weak var original: (any UIAdaptivePresentationControllerDelegate)?

        func presentationControllerDidAttemptToDismiss(_ controller: UIPresentationController) {
            original?.presentationControllerDidAttemptToDismiss?(controller)
            action()
        }

        nonisolated override func responds(to selector: Selector!) -> Bool {
            if super.responds(to: selector) { return true }
            return MainActor.assumeIsolated { original?.responds(to: selector) ?? false }
        }
        nonisolated override func forwardingTarget(for selector: Selector!) -> Any? {
            nonisolated(unsafe) var target: Any?
            MainActor.assumeIsolated { target = original }
            return target
        }
    }
}
