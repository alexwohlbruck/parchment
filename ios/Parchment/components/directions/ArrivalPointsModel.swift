import Foundation
import Observation

/// The large place a trip ends in and the precise places to arrive at there (`useDestinationArrivals`), covering
/// destinations set from a place page, a map tap or a link.
@Observable
final class DestinationArrivalsModel {
    private(set) var parent: Place?
    private(set) var points: [Place] = []

    @ObservationIgnored private let service: ArrivalPointsService

    init(service: ArrivalPointsService = .shared) {
        self.service = service
    }

    func load(_ target: ArrivalTarget, mode: String) async {
        guard let found = try? await service.points(id: target.id, lat: target.lat, lng: target.lng, mode: mode),
              !Task.isCancelled
        else { return }
        parent = found.parent
        points = found.places
    }

    func clear() {
        parent = nil
        points = []
    }
}

/// Each suggestion's arrival points, fetched once per mode for the first few big places (`useArrivalPoints`).
@Observable
final class SuggestionArrivalsModel {
    private(set) var found: [String: [Place]] = [:]

    @ObservationIgnored private var asked: Set<String> = []
    @ObservationIgnored private let service: ArrivalPointsService

    init(service: ArrivalPointsService = .shared) {
        self.service = service
    }

    private static func key(_ id: String, _ mode: String) -> String { "\(mode):\(id)" }

    func points(for id: String, mode: String) -> [Place] {
        found[Self.key(id, mode)] ?? []
    }

    func load(_ results: [AutocompleteResult], mode: String) {
        let parents = results.filter { ArrivalPoints.offered(presetId: $0.arrivalPresetId, mode: mode) }.prefix(ArrivalPoints.maxParents)
        for result in parents {
            let key = Self.key(result.id, mode)
            guard asked.insert(key).inserted else { continue }
            Task { [service] in
                do {
                    let response = try await service.points(id: result.id, mode: mode)
                    found[key] = response.places
                } catch {
                    asked.remove(key)
                }
            }
        }
    }
}
