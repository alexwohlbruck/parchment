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
        }
        #if DEBUG
        if let fixture = LaunchFixture.name {
            if WatchFixture.context(fixture) != nil { WatchSessionStore.shared.useFixture() }
            WatchContextStore.shared.useFixture(fixture)
            GuidanceMirrorStore.shared.useFixture(fixture)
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
