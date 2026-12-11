import Foundation
import Observation

/// The routing engines the server offers and the preferences each takes, for the preference controls.
@Observable
final class RoutingEnginesStore {
    static let shared = RoutingEnginesStore()

    private(set) var engines: [RoutingEngine] = []

    @ObservationIgnored private let service: RoutingEnginesService

    init(service: RoutingEnginesService = .shared) {
        self.service = service
    }

    func refresh() async {
        guard let engines = try? await service.engines() else { return }
        self.engines = engines
    }

    func selected(_ stored: String?) -> RoutingEngine? {
        PreferenceControls.selectedEngine(engines, stored: stored)
    }
}
