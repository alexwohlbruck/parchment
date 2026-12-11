import CoreSpotlight
import ParchmentKit
import SwiftUI
import UserNotifications

@main
struct ParchmentApp: App {
    @UIApplicationDelegateAdaptor private var appDelegate: ParchmentAppDelegate

    init() {
        AuthBootstrap.shared.install()
        #if DEBUG
        if LaunchOptions.platformFixture || LaunchOptions.activityPreview != nil {
            PlatformFixture.install()
        } else {
            PlatformSnapshotService.shared.start()
        }
        #else
        PlatformSnapshotService.shared.start()
        #endif
        AppIntentLinks.open = PlatformLinks.open
        GuidanceActivityActions.end = { GuidanceStore.shared.stop() }
        GuidanceActivityActions.toggleMute = {
            guard let mode = GuidanceStore.shared.session?.mode else { return }
            GuidanceSettingsStore.shared.toggleMute(mode)
        }
    }

    var body: some Scene {
        WindowGroup {
            AppView()
                .modifier(LaunchDynamicType())
                .modifier(PageHandoff())
                .onOpenURL(perform: PlatformLinks.open)
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    if let url = activity.webpageURL { PlatformLinks.open(url) }
                }
                .onContinueUserActivity(CSSearchableItemActionType) { activity in
                    if let path = SpotlightIndex.path(activity) { Router.shared.open(path) }
                }
        }
        .handlesExternalEvents(matching: ["*"])
        .commands {
            UndoCommands()
            AppCommands()
        }

        #if targetEnvironment(macCatalyst)
        WindowGroup(id: SettingsWindow.id) { SettingsWindow() }
            .handlesExternalEvents(matching: [])
        #endif
    }
}

/// System callbacks SwiftUI has no scene API for.
final class ParchmentAppDelegate: NSObject, UIApplicationDelegate, @preconcurrency UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication, configurationForConnecting session: UISceneSession,
                     options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        let configuration = UISceneConfiguration(name: nil, sessionRole: session.role)
        if session.role == .windowApplication { configuration.delegateClass = ParchmentSceneDelegate.self }
        return configuration
    }

    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        PushRegistration.shared.didRegister(deviceToken: deviceToken)
    }

    /// A look notification opens the friend who checked.
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        guard let viewer = LookNotifications.viewer(in: response.notification.request.content.userInfo) else { return }
        Router.shared.push(.friendDetail(handle: viewer))
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async
        -> UNNotificationPresentationOptions {
        notification.request.content.userInfo["t"] as? String == "look" ? [.banner, .list, .sound] : []
    }

    /// A relaunch for the offline packages' background session: recreate it and let it report in.
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        guard identifier == OfflinePackageDownloader.identifier else { return completionHandler() }
        OfflinePackageDownloader.shared.backgroundCompletion = completionHandler
        OfflinePackageDownloader.shared.start()
    }
}

/// The open place, directions or canvas page, for a Mac or iPad to continue in the browser.
private struct PageHandoff: ViewModifier {
    func body(content: Content) -> some View {
        let url = HandoffLinks.webpageURL(for: Router.shared.route, server: ServerStore.shared.selected)
        content.userActivity(HandoffLinks.activityType, isActive: url != nil) { activity in
            activity.webpageURL = url
            activity.isEligibleForHandoff = true
        }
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
