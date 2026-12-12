import ParchmentKit
import SwiftUI

@main
struct ParchmentWatchApp: App {
    @Environment(\.scenePhase) private var scenePhase

    init() {
        WatchSessionStore.shared.onSignedOut = {
            WatchContextStore.shared.wipe()
            TravelTimesStore.shared.wipe()
            GuidanceMirrorStore.shared.clear()
            NearbyStore.shared.wipe()
            LeaveByStore.shared.wipe()
            ImageStore.shared.wipe()
            WatchNotifications.wipe()
            GlanceService.wipe()
        }
        #if DEBUG
        if let fixture = LaunchFixture.name {
            WatchSessionStore.shared.useFixture(fixture)
            WatchContextStore.shared.useFixture(fixture)
            GuidanceMirrorStore.shared.useFixture(fixture)
            WatchRouter.shared.path = LaunchFixture.path
            return
        }
        #endif
        PhoneLink.shared.start()
    }

    var body: some Scene {
        WindowGroup {
            WatchRootView()
        }
        .onChange(of: scenePhase) { _, phase in
            Task { _ = await PhoneLink.shared.send(.watchActive(phase == .active)) }
        }
    }
}
