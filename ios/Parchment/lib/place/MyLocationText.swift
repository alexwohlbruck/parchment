import Foundation
import ParchmentKit

/// What `MyLocation.vue` says about where the user is.
nonisolated enum MyLocationText {
    /// The place the user is inside, else their address, else the coordinates to 5 decimals; nil without a fix.
    static func label(_ place: Place?, at position: Coordinates?) -> String? {
        guard let position else { return nil }
        let named = place?.id.hasPrefix("coords/") == true ? nil : place?.name?.value.nilIfEmpty
        return named
            ?? PlaceDetails.formatAddress(place?.address?.value).nilIfEmpty
            ?? String(format: "%.5f, %.5f", position.lat, position.lng)
    }

    /// The accuracy as guidance's banner rounds a distance, e.g. 10 m or 30 ft.
    static func accuracy(_ meters: Double?, metric: Bool) -> (value: String, unit: String)? {
        guard let meters, meters >= 0 else { return nil }
        let distance = GuidanceDisplay.bannerDistance(meters, metric: metric)
        return (distance.value, distance.unit.rawValue)
    }

    /// Before the place answers, the page is built on the bare point, as the web's partial place.
    static func pointPlace(at position: Coordinates) -> Place {
        var place = Place(id: "")
        place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: position), sourceId: "local",
                                         timestamp: ISO8601DateFormatter().string(from: .now))
        return place
    }
}
