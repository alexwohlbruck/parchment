import SwiftUI

@main
struct ParchmentApp: App {
    @UIApplicationDelegateAdaptor private var appDelegate: ParchmentAppDelegate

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
                .modifier(LaunchDynamicType())
                .onOpenURL(perform: open)
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    if let url = activity.webpageURL { open(url) }
                }
        }
        .commands { UndoCommands() }
    }
}

/// System callbacks SwiftUI has no scene API for.
final class ParchmentAppDelegate: NSObject, UIApplicationDelegate {
    /// A relaunch for the offline packages' background session: recreate it and let it report in.
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        guard identifier == OfflinePackageDownloader.identifier else { return completionHandler() }
        OfflinePackageDownloader.shared.backgroundCompletion = completionHandler
        OfflinePackageDownloader.shared.start()
    }
}

/// `-dynamic-type ax5` in Debug builds; the system setting otherwise.
private struct LaunchDynamicType: ViewModifier {
    func body(content: Content) -> some View {
        #if DEBUG
        // A trait override on the window reaches the sheets too, which an environment value doesn't.
        content.onAppear {
            guard LaunchOptions.dynamicType == "ax5" else { return }
            for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
                for window in scene.windows { window.traitOverrides.preferredContentSizeCategory = .accessibilityExtraExtraExtraLarge }
            }
        }
        #else
        content
        #endif
    }
}
