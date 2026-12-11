import SwiftUI
import UIKit

/// The palette's own window, above the phone's sheets, the iPad card and Settings, so it opens over whatever is
/// showing. Hidden while the palette is closed, so it never takes a touch then.
@MainActor
enum CommandPaletteWindow {
    private static var window: UIWindow?

    static func update(visible: Bool) {
        if visible { show() } else { hide() }
    }

    private static func show() {
        if window == nil {
            guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
            let window = UIWindow(windowScene: scene)
            let host = UIHostingController(rootView: CommandPaletteRoot())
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
    @Bindable private var store = CommandStore.shared

    var body: some View {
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
