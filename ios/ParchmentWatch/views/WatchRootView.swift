import ParchmentKit
import SwiftUI

/// The pages the home list opens.
enum WatchPage: Hashable {
    case route(WatchDestination, subtitle: String?)
    case saved
    case steps([WatchRoute.Step])
    case guidance
    case account
    case map(WatchMapTarget)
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
}

struct WatchRootView: View {
    @State private var session = WatchSessionStore.shared

    var body: some View {
        switch session.state {
        case .signedOut: SignedOutView()
        case .waitingForPhone: SignInProgressView(text: t("watch.signIn.finishOnPhone"), cancel: session.cancelWaiting)
        case .signingIn(let handle): SignInProgressView(text: t("watch.signIn.fromPhone", ["handle": handle]))
        case .signedIn: HomeView()
        }
    }
}
