import SwiftUI

@main
struct ParchmentApp: App {
    init() {
        AuthBootstrap.shared.install()
        GuidanceActivityActions.end = { GuidanceStore.shared.stop() }
        GuidanceActivityActions.toggleMute = {
            guard let mode = GuidanceStore.shared.session?.mode else { return }
            GuidanceSettingsStore.shared.toggleMute(mode)
        }
    }

    /// The app's own scheme, or a public link on the web app's domain, which keeps the host so the view asks that
    /// server.
    private func open(_ url: URL) {
        if url.scheme == "parchment" {
            PublicLinkStore.shared.originHost = nil
            Router.shared.open(url.path.isEmpty ? "/" : url.path)
        } else if let path = PublicLinks.claimedPath(url) {
            PublicLinkStore.shared.originHost = url.host()
            Router.shared.open(path)
        }
    }

    var body: some Scene {
        WindowGroup {
            AppView()
                .onOpenURL(perform: open)
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    if let url = activity.webpageURL { open(url) }
                }
        }
        .commands { UndoCommands() }
    }
}
