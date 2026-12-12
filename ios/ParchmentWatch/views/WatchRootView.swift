import ParchmentKit
import SwiftUI
import WidgetKit

/// The pages the home list opens.
enum WatchPage: Hashable {
    case route(WatchDestination, subtitle: String?)
    case saved
    case steps([WatchRoute.Step])
    case guidance
    case account
    case guidanceSettings
    case nearby
    case stop(WatchContext.Stop)
    case line(station: NearbyStation, line: NearbyStation.Line)
    case search
    case results(WatchSearchQuery)
    /// A search result's place page; opening it adds the place to the recents.
    case result(WatchSearchResult)
    case place(WatchPlaceRef)
    case collections
    case collection(String)
    case offline
    case friends
    case friend(String)
    case map(WatchMapTarget)
    case marked(String)
}

/// The home stack's path, so Start can open guidance and guidance's end can return home.
@Observable
final class WatchRouter {
    static let shared = WatchRouter()

    var path: [WatchPage] = []

    func showGuidance() {
        if path.last != .guidance { path.append(.guidance) }
    }

    func home() {
        path = []
    }

    /// A complication, control or Live Activity opened the app.
    func open(_ link: WatchDeepLink) {
        switch link {
        case .nearby:
            path = [.nearby]
        case .guidance:
            path = GuidanceMirrorStore.shared.isGuiding ? [.guidance] : []
        case .home:
            guard let home = WatchContextStore.shared.context?.frequents.first(where: { $0.kind == .home }) else { return path = [] }
            path = [.route(WatchDestination(name: home.name, coordinates: home.coordinates), subtitle: nil)]
        case .leaveBy:
            guard let leave = LeaveByStore.shared.leave else { return path = [] }
            path = [.route(WatchDestination(name: leave.destination.name, coordinates: leave.destination.coordinates), subtitle: nil)]
        }
    }

    /// The phone's Live Activity, tapped in the Smart Stack: guidance if it's running, else the departure's stop.
    func openLiveActivity() {
        open(GuidanceMirrorStore.shared.isGuiding ? .guidance : .nearby)
    }
}

struct WatchRootView: View {
    @State private var session = WatchSessionStore.shared

    var body: some View {
        Group {
            #if DEBUG
            if let page = LaunchFixture.screen, ["complications", "complications-small", "smart-stack"].contains(page) {
                ComplicationGallery(page: page)
            } else {
                screen
            }
            #else
            screen
            #endif
        }
        .onOpenURL { url in
            if let link = WatchDeepLink(url) { WatchRouter.shared.open(link) }
        }
        .onContinueUserActivity(NSUserActivityTypeLiveActivity) { _ in
            WatchRouter.shared.openLiveActivity()
        }
    }

    @ViewBuilder
    private var screen: some View {
        switch session.state {
        case .signedOut: SignedOutView()
        case .waitingForPhone: SignInProgressView(text: t("watch.signIn.finishOnPhone"), cancel: session.cancelWaiting)
        case .signingIn(let handle): SignInProgressView(text: t("watch.signIn.fromPhone", ["handle": handle]))
        case .signedIn: HomeView()
        }
    }
}
