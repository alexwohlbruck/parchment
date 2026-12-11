import AppIntents
import Foundation
import ParchmentKit

/// Tells the system about trips to saved places, so Siri and Maps can suggest them.
enum PlatformDonations {
    /// How close a stop has to be to a saved place to count as a trip there.
    static let matchMeters = 75.0

    static func directions(to point: Coordinates, mode: String) {
        guard let snapshot = PlatformSnapshotFile.read(), let place = place(near: point, in: snapshot) else { return }
        let intent = GetDirectionsIntent(place: place, mode: TravelModeEnum(rawValue: mode))
        Task { _ = try? await IntentDonationManager.shared.donate(intent: intent) }
    }

    static func place(near point: Coordinates, in snapshot: PlatformSnapshot) -> PlaceEntity? {
        let saved = snapshot.frequents.map(PlaceEntity.init) + snapshot.places.map(PlaceEntity.init)
        return saved
            .map { ($0, GeoLine.haversineMeters(point.lat, point.lng, $0.coordinates.lat, $0.coordinates.lng)) }
            .filter { $0.1 <= matchMeters }
            .min { $0.1 < $1.1 }?.0
    }
}
