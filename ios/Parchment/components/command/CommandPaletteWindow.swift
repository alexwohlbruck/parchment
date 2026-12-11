import SwiftUI
import UIKit

/// The palette's own window, above the phone's sheets, the iPad card and Settings, so it opens over whatever is
/// showing. Hidden while the palette is closed, so it never takes a touch then.
@MainActor
enum CommandPaletteWindow {
    private static var window: UIWindow?

    /// Shown over the window whose palette opened.
    static func update(visible: Bool, in scope: WindowScope) {
        if visible { show(in: scope) } else { hide() }
    }

    private static func show(in scope: WindowScope) {
        guard let scene = scope.scene else { return }
        let root = AnyView(CommandPaletteRoot().windowScope(scope))
        if let window, let host = window.rootViewController as? UIHostingController<AnyView> {
            if window.windowScene !== scene { window.windowScene = scene }
            host.rootView = root
        } else {
            let window = UIWindow(windowScene: scene)
            let host = UIHostingController(rootView: root)
            host.view.backgroundColor = .clear
            window.rootViewController = host
            window.windowLevel = .alert
            self.window = window
            ThemeStore.shared.apply()
        }
        window?.isHidden = false
        window?.makeKey()
    }

    private static func hide() {
        guard let window, !window.isHidden else { return }
        window.isHidden = true
        window.windowScene?.windows.first { $0 !== window && $0.windowLevel == .normal }?.makeKey()
    }
}

private struct CommandPaletteRoot: View {
    @Environment(CommandStore.self) private var store

    var body: some View {
        @Bindable var store = store
        ZStack {
            if store.isPaletteOpen {
                CommandPalette().transition(.opacity.combined(with: .scale(scale: 0.97, anchor: .top)))
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .animation(.smooth(duration: 0.2), value: store.isPaletteOpen)
        .signOutConfirmation(isPresented: $store.confirmingSignOut)
        .tint(Theme.primary)
    }
}
