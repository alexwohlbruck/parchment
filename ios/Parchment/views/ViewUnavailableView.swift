import SwiftUI

/// `ViewUnavailable.vue`: a view that couldn't open. Offline it says so with Retry; coming back online opens it.
struct ViewUnavailableView: View {
    let route: AppRoute

    private let connectivity = ConnectivityStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        Group {
            if connectivity.isOffline {
                OfflineListState(retry: open)
            } else {
                ContentUnavailableView("offline.viewUnavailable.title", systemImage: "exclamationmark.triangle",
                                       description: Text("offline.viewUnavailable.description"))
            }
        }
        .onChange(of: connectivity.isOffline) { wasOffline, offline in
            if wasOffline, !offline { open() }
        }
    }

    private var target: String { ViewUnavailableTarget.path(from: route) }

    private func open() {
        router.replace(with: RouteParser.route(from: target))
    }
}

/// Where Retry goes: the `from` path, only when it's a path in the app.
nonisolated enum ViewUnavailableTarget {
    static func path(from route: AppRoute) -> String {
        guard case .offline(let from) = route, let from, from.hasPrefix("/"), !from.hasPrefix("//") else { return "/" }
        return from
    }
}
