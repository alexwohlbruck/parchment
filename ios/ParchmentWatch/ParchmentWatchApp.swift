import ParchmentKit
import SwiftUI
import WatchKit

@main
struct ParchmentWatchApp: App {
    @WKApplicationDelegateAdaptor private var delegate: WatchAppDelegate
    @Environment(\.scenePhase) private var scenePhase

    private static let backgroundRefresh = "server"

    init() {
        WatchSessionStore.shared.onSignedOut = {
            WatchKeysStore.shared.wipe(.signedOut)
            ArrivalRelay.shared.wipe()
            WatchContextStore.shared.wipe()
            TravelTimesStore.shared.wipe()
            GuidanceMirrorStore.shared.clear()
            NearbyStore.shared.wipe()
            LeaveByStore.shared.wipe()
            ImageStore.shared.wipe()
            WatchNotifications.wipe()
            GlanceService.wipe()
            MapTileStore.shared.wipe()
            RouteCorridor.shared.clear()
            OfflineAreasStore.shared.wipe()
            MarkedLocationsStore.shared.wipe()
            BacktrackStore.shared.wipe()
        }
        #if DEBUG
        if let fixture = LaunchFixture.name {
            WatchSessionStore.shared.useFixture(fixture)
            WatchContextStore.shared.useFixture(fixture)
            GuidanceMirrorStore.shared.useFixture(fixture)
            WatchRouter.shared.path = LaunchFixture.path
            // `-watch-link YES` keeps the phone link up, so a fixture screen gets the paired phone's pictures.
            if UserDefaults.standard.bool(forKey: "watch-link") { PhoneLink.shared.start() }
            return
        }
        if LaunchFixture.screen != nil { WatchRouter.shared.path = LaunchFixture.path }
        #endif
        PhoneLink.shared.start()
    }

    var body: some Scene {
        WindowGroup {
            #if DEBUG
            if let size = LaunchFixture.textSize {
                WatchRootView().dynamicTypeSize(size)
            } else {
                WatchRootView()
            }
            #else
            WatchRootView()
            #endif
        }
        .onChange(of: scenePhase) { _, phase in
            Task { _ = await PhoneLink.shared.send(.watchActive(phase == .active)) }
            guard phase == .active else { return }
            BacktrackStore.shared.expire()
            Self.refresh()
            WatchPush.register()
        }
        .backgroundTask(.appRefresh(Self.backgroundRefresh)) {
            await Self.refreshInBackground()
        }
        .backgroundTask(.urlSession(OfflineDownloads.identifier)) {
            await withCheckedContinuation { done in OfflineDownloads.shared.handleBackgroundEvents { done.resume() } }
        }
    }

    /// The server's places and settings, on open and when a session arrives.
    @MainActor
    static func refresh() {
        let session = WatchSessionStore.shared
        guard session.isSignedIn else { return }
        Task { await WatchContextStore.shared.refresh(api: session.api, maxAge: 60) }
        OfflineDownloads.shared.run()
        scheduleBackgroundRefresh()
    }

    @MainActor
    private static func refreshInBackground() async {
        let session = WatchSessionStore.shared
        guard session.isSignedIn else { return }
        await WatchContextStore.shared.refresh(api: session.api, maxAge: WatchServerSync.refreshGap / 2)
        OfflineDownloads.shared.run()
        scheduleBackgroundRefresh()
    }

    @MainActor
    private static func scheduleBackgroundRefresh() {
        WKApplication.shared().scheduleBackgroundRefresh(withPreferredDate: .now.addingTimeInterval(WatchServerSync.refreshGap),
                                                         userInfo: backgroundRefresh as NSString) { _ in }
    }
}
