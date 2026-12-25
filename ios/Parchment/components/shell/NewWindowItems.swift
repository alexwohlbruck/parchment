import SwiftUI

/// "Open in new window" for a row's or page's menu, where the device has windows (iPad and Mac).
struct OpenInNewWindowButton: View {
    let route: AppRoute?

    var body: some View {
        if WindowOpener.isAvailable, let route {
            Button("general.openInNewWindow", systemImage: "macwindow.badge.plus") { WindowOpener.open(route) }
        }
    }
}

extension View {
    /// The row's page opens in a new window on ⌘-click, and when the row is dragged out to the screen's edge.
    func opensInNewWindow(_ route: AppRoute?) -> some View {
        modifier(NewWindowGestures(route: route))
    }
}

private struct NewWindowGestures: ViewModifier {
    let route: AppRoute?

    func body(content: Content) -> some View {
        if WindowOpener.isAvailable, let route {
            content
                .gesture(CommandClick { WindowOpener.open(route) })
                .onDrag { WindowOpener.itemProvider(for: route) }
                .accessibilityAction(named: Text("general.openInNewWindow")) { WindowOpener.open(route) }
        } else {
            content
        }
    }
}

/// A click with ⌘ held; any other tap falls through to the row's own action.
struct CommandClick: UIGestureRecognizerRepresentable {
    var action: () -> Void

    func makeUIGestureRecognizer(context: Context) -> UITapGestureRecognizer {
        let recognizer = UITapGestureRecognizer()
        recognizer.delegate = context.coordinator
        return recognizer
    }

    /// Accessibility activates a view through its gesture too, with no ⌘ held: that must not open a window.
    func handleUIGestureRecognizerAction(_ recognizer: UITapGestureRecognizer, context: Context) {
        if recognizer.state == .ended, recognizer.modifierFlags.contains(.command) { action() }
    }

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            recognizer.modifierFlags.contains(.command)
        }

        /// The row's own tap waits to see whether this was a ⌘-click.
        func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
            other is UITapGestureRecognizer
        }
    }
}
