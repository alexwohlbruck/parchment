import Foundation
import Observation
import ParchmentKit

/// Stepping through a leg's turns away from the route, as the web's `route-preview.store.ts`. A nil step is the overview.
@Observable
final class RoutePreviewStore {
    static let shared = RoutePreviewStore()

    private(set) var route: NavRoute?
    private(set) var trip: TripOption?
    private(set) var legIndex = 0
    var stepIndex: Int?

    var steps: [NavStep] { route?.steps ?? [] }
    var mode: String { TravelMode.canonical(route?.segments.first?.mode ?? "walking") }

    func open(trip: TripOption, legIndex: Int) {
        self.trip = trip
        self.legIndex = legIndex
        route = LegNavigation.route(trip, legIndex: legIndex)
        stepIndex = nil
    }

    func close() {
        route = nil
        trip = nil
        stepIndex = nil
    }

    func next() {
        guard !steps.isEmpty else { return }
        stepIndex = min((stepIndex ?? -1) + 1, steps.count - 1)
    }

    func previous() {
        guard let stepIndex else { return }
        self.stepIndex = stepIndex > 0 ? stepIndex - 1 : nil
    }
}
