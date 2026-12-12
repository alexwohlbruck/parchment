import Foundation
import Observation
import ParchmentKit

/// One destination's route overview (31b): up to 3 routes in the chosen mode (31o), re-planned when the mode changes.
@Observable
final class RouteOverviewModel {
    enum State: Equatable {
        case loading
        case routes([WatchRoute])
        case noRoute
        case offline
    }

    let destination: WatchDestination
    let subtitle: String?
    private(set) var mode: String
    private(set) var state: State = .loading
    /// The chosen route, which the map, steps and Start follow.
    var selected = 0

    @ObservationIgnored private var task: Task<Void, Never>?

    init(destination: WatchDestination, subtitle: String?, context: WatchContext?) {
        self.destination = destination
        self.subtitle = subtitle
        mode = context?.mode(to: destination.coordinates) ?? WatchModes.normalized(nil)
        #if DEBUG
        if let forced = UserDefaults.standard.string(forKey: "watch-mode") { mode = forced }
        #endif
    }

    var routes: [WatchRoute] {
        if case .routes(let routes) = state { routes } else { [] }
    }

    var route: WatchRoute? {
        routes.indices.contains(selected) ? routes[selected] : routes.first
    }

    /// The chosen route's line, once there is one.
    var path: [Coordinates] { route?.path ?? [] }

    func select(_ mode: String) {
        guard mode != self.mode else { return }
        self.mode = mode
        plan()
    }

    func plan() {
        task?.cancel()
        state = .loading
        selected = 0
        let mode = mode
        #if DEBUG
        if LaunchFixture.name != nil { return state = .routes(WatchFixture.routes(to: destination, mode: mode)) }
        #endif
        let fallback = WatchContextStore.shared.context?.phoneLocation
        task = Task {
            guard let here = await WatchLocation.shared.here(fallback: fallback) else { return state = .offline }
            do {
                let routes = try await WatchRouteService.routes(from: here, to: destination, mode: mode, api: WatchSessionStore.shared.api)
                guard !Task.isCancelled else { return }
                state = routes.isEmpty ? .noRoute : .routes(routes)
            } catch {
                guard !Task.isCancelled else { return }
                state = (error as? ApiError)?.kind == .offline || (error as? ApiError)?.statusCode == nil ? .offline : .noRoute
            }
        }
    }
}
