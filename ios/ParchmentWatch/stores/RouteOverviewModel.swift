import Foundation
import Observation
import ParchmentKit

/// One destination's route overview (31b): the fastest plan in the chosen mode, re-planned when the mode changes.
@Observable
final class RouteOverviewModel {
    enum State: Equatable {
        case loading
        case route(WatchRoute)
        case noRoute
        case offline
    }

    let destination: WatchDestination
    let subtitle: String?
    private(set) var mode: String
    private(set) var state: State = .loading

    @ObservationIgnored private var task: Task<Void, Never>?

    init(destination: WatchDestination, subtitle: String?, context: WatchContext?) {
        self.destination = destination
        self.subtitle = subtitle
        mode = context?.mode(to: destination.coordinates) ?? WatchModes.normalized(nil)
    }

    /// The planned line, once there is one.
    var path: [Coordinates] {
        if case .route(let route) = state { route.path } else { [] }
    }

    func select(_ mode: String) {
        guard mode != self.mode else { return }
        self.mode = mode
        plan()
    }

    func plan() {
        task?.cancel()
        state = .loading
        let mode = mode
        #if DEBUG
        if LaunchFixture.name != nil { return state = .route(WatchFixture.route(to: destination, mode: mode)) }
        #endif
        let fallback = WatchContextStore.shared.context?.phoneLocation
        task = Task {
            guard let here = await WatchLocation.shared.here(fallback: fallback) else { return state = .offline }
            do {
                let route = try await WatchRouteService.route(from: here, to: destination, mode: mode, api: WatchSessionStore.shared.api)
                guard !Task.isCancelled else { return }
                state = route.map(State.route) ?? .noRoute
            } catch {
                guard !Task.isCancelled else { return }
                state = (error as? ApiError)?.kind == .offline || (error as? ApiError)?.statusCode == nil ? .offline : .noRoute
            }
        }
    }
}
