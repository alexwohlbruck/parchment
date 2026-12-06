import Observation

/// The place the panel shows, as `place.store.ts`, and how its load went.
@Observable
final class PlaceStore {
    static let shared = PlaceStore()

    enum Failure: Equatable {
        case unavailable, offline
    }

    /// The route whose place this is. Nil for a seed waiting for its route to open.
    var route: AppRoute?
    var currentPlace: Place?
    var loading = false
    var failure: Failure?

    func state(for route: AppRoute) -> (place: Place?, loading: Bool, failure: Failure?) {
        guard self.route == route else { return (nil, true, nil) }
        return (currentPlace, loading, failure)
    }
}
