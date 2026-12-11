import Foundation
import ParchmentKit

// The web's current-location.ts, shared-link-waypoints.ts and waypoint-label.ts, and the stops a request is built from.

enum Waypoints {
    static let currentLocationId = SearchResults.currentLocationId

    private static func local<T: Codable & Sendable & Equatable>(_ value: T) -> AttributedValue<T> {
        AttributedValue(value: value, sourceId: "local")
    }

    private static func pointGeometry(_ lat: Double, _ lng: Double) -> AttributedValue<PlaceGeometry> {
        local(PlaceGeometry(type: .point, center: Coordinates(lat: lat, lng: lng)))
    }

    /// The "Current location" stop at a position already known. `name` is the localised label.
    static func currentLocation(lat: Double, lng: Double, name: String = "Current location") -> Waypoint {
        var place = Place(id: currentLocationId)
        place.name = local(name)
        place.placeType = local("current_location")
        place.geometry = pointGeometry(lat, lng)
        return Waypoint(point: Coordinates(lat: lat, lng: lng), place: place)
    }

    static func isCurrentLocation(_ waypoint: Waypoint) -> Bool {
        waypoint.place?.id == currentLocationId
    }

    /// Stops for a shared link: a stub place with the label (and id, when the link had one) that renders at once.
    static func sharedLink(_ shared: [DirectionsUrlWaypoint]) -> [Waypoint] {
        shared.enumerated().map { i, w in
            let point = Coordinates(lat: w.lat, lng: w.lng)
            guard w.label != nil || w.id != nil else { return Waypoint(point: point) }
            var place = Place(id: w.id ?? "\(DirectionsUrl.sharedWaypointPrefix)\(i)")
            place.name = local(w.label ?? "")
            place.placeType = local("shared_location")
            place.geometry = pointGeometry(w.lat, w.lng)
            return Waypoint(point: point, place: place)
        }
    }

    /// The text a stop's field shows: its place's name, else its coordinates; empty for Current location, which shows a chip.
    static func label(_ waypoint: Waypoint) -> String {
        if isCurrentLocation(waypoint) { return "" }
        if let name = waypoint.place.map(SearchResults.name), !name.isEmpty { return name }
        guard let point = waypoint.point else { return "" }
        return String(format: "%.5f, %.5f", locale: Locale(identifier: "en_US_POSIX"), point.lat, point.lng)
    }

    static func isCoordinateLabel(_ text: String) -> Bool {
        text.wholeMatch(of: /-?\d+\.\d+,\s*-?\d+\.\d+/) != nil
    }

    /// The stops a request sends, skipping any without a position. Motion rides on a current-location origin only.
    static func tripStops(_ waypoints: [Waypoint], arriveBy: String? = nil, originMotion: StartMotion? = nil) -> [TripStop] {
        let placed = waypoints.filter { $0.point != nil }
        return placed.enumerated().map { i, wp in
            let address = wp.place?.address?.value
            return TripStop(
                point: wp.point!,
                label: wp.place.map(SearchResults.name) ?? "",
                address: address?.street1?.nilIfEmpty ?? address?.formatted?.nilIfEmpty,
                arriveBy: i == placed.count - 1 ? arriveBy : nil,
                motion: i == 0 && isCurrentLocation(wp) ? originMotion : nil
            )
        }
    }

    /// The stops as a link writes them: label for named places, id only when it names a source.
    static func urlWaypoints(_ waypoints: [Waypoint]) -> [DirectionsUrlWaypoint] {
        waypoints.compactMap { wp in
            guard let point = wp.point else { return nil }
            let label = wp.place.map(SearchResults.name)?.nilIfEmpty
            return DirectionsUrlWaypoint(lat: point.lat, lng: point.lng, label: label,
                                         id: DirectionsUrl.shareableWaypointId(wp.place?.id))
        }
    }
}
