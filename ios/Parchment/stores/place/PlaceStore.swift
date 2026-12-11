import Observation

/// The place the panel shows, as `place.store.ts`, and how its load went.
@Observable
final class PlaceStore {
    static var shared: PlaceStore { WindowRegistry.shared.active.place }

    enum Failure: Equatable {
        case unavailable, offline
    }

    /// The route whose place this is. Nil for a seed waiting for its route to open.
    var route: AppRoute?
    var currentPlace: Place?
    var loading = false
    var failure: Failure?
    /// Only device data shows, with no connection (21c): a saved area's row or a local seed.
    var shownOffline = false

    func state(for route: AppRoute) -> (place: Place?, loading: Bool, failure: Failure?, shownOffline: Bool) {
        guard self.route == route else { return (nil, true, nil, false) }
        return (currentPlace, loading, failure, shownOffline)
    }
}
