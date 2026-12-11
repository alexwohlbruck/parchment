import Foundation
import Observation
import ParchmentKit

/// The places a guidance panel puts on the map (`useResultMarkers.ts`): drawn as search results, a tap picks one.
@Observable
final class GuidanceResultsStore {
    static let shared = GuidanceResultsStore()

    private(set) var places: [Place] = []
    @ObservationIgnored private var onPick: ((String) -> Void)?

    func show(_ places: [Place], onPick: @escaping (String) -> Void) {
        self.places = places
        self.onPick = onPick
    }

    func clear() {
        places = []
        onPick = nil
    }

    func pick(_ id: String) { onPick?(id) }

    /// The bounds that hold every place and `around`, for framing them.
    func bounds(around: Coordinates?) -> MapBounds? {
        let points = places.compactMap { $0.geometry?.value.center } + (around.map { [$0] } ?? [])
        guard let first = points.first else { return nil }
        return points.dropFirst().reduce(MapBounds(north: first.lat, south: first.lat, east: first.lng, west: first.lng)) {
            MapBounds(north: max($0.north, $1.lat), south: min($0.south, $1.lat), east: max($0.east, $1.lng), west: min($0.west, $1.lng))
        }
    }
}
