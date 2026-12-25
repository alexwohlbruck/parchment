import SwiftUI

/// Settings in its own window on the Mac (24g), opened by ⌘, or any settings link. Closing the window closes
/// Settings; Settings closing elsewhere (signing out) closes the window.
struct SettingsWindow: View {
    static let id = "settings"
    /// So the map window doesn't open a second one when a restored Settings window reopens Settings.
    static private(set) var isOpen = false
    /// About System Settings' size; the minimum keeps the sidebar and a full-width pane side by side.
    static let defaultSize = CGSize(width: 780, height: 640)
    static let minimumSize = CGSize(width: 680, height: 480)

    @Environment(\.dismissWindow) private var dismissWindow
    @Environment(Router.self) private var router
    private let auth = AuthStore.shared

    var body: some View {
        SettingsView()
            .syncQueueSheet()
            .aboutSheet()
            .tint(Theme.primary)
            .macWindow(minimum: Self.minimumSize)
            .onAppear {
                Self.isOpen = true
                if !router.isSettingsOpen { router.push(.settings) }
            }
            .onDisappear {
                Self.isOpen = false
                router.dismissSettings()
            }
            .onChange(of: router.isSettingsOpen) { _, open in if !open { dismissWindow(id: Self.id) } }
            .onChange(of: auth.isSignedIn) { _, signedIn in if !signedIn { dismissWindow(id: Self.id) } }
    }
}
