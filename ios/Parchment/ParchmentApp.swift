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

    var body: some Scene {
        WindowGroup {
            AppView()
                .onOpenURL { url in
                    guard url.scheme == "parchment" else { return }
                    Router.shared.open(url.path.isEmpty ? "/" : url.path)
                }
        }
    }
}
