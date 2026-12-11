import Foundation
import ParchmentKit

/// Port of `web/src/lib/ask/ask-trip.ts` and the waypoint choice in `useAskTripPreview.ts`.
nonisolated enum AskTrips {
    /// An endpoint this close to the current location is the current location.
    static let sameSpotMeters = 50.0

    /// An endpoint Ask named, as the place a Directions stop expects.
    static func endpointPlace(_ endpoint: AskEndpoint) -> Place {
        let id = endpoint.placeId ?? LocalSearch.coordinatePlaceId(endpoint.lat, endpoint.lng)
        return LocalSearch.place(id: id, name: endpoint.name ?? "\(LocalSearch.number(endpoint.lat)), \(LocalSearch.number(endpoint.lng))",
                                 at: Coordinates(lat: endpoint.lat, lng: endpoint.lng), externalIds: LocalSearch.externalIds(placeId: id))
    }

    /// The stop an endpoint becomes: the current location for `here` or within 50 m of it, else the named place.
    static func waypoint(_ endpoint: AskEndpoint, currentLocation: Waypoint?, makeCurrent: (Coordinates) -> Waypoint?) -> Waypoint {
        let point = Coordinates(lat: endpoint.lat, lng: endpoint.lng)
        if endpoint.here == true, let here = makeCurrent(point) { return here }
        if let current = currentLocation, let at = current.point,
           GeoLine.haversineMeters(at.lat, at.lng, point.lat, point.lng) < sameSpotMeters {
            return current
        }
        return Waypoint(point: point, place: endpointPlace(endpoint))
    }

    /// Every stop of the trip, with each stay and an arrive-by time on the destination.
    static func waypoints(_ trip: AskTrip, currentLocation: Waypoint?, makeCurrent: (Coordinates) -> Waypoint?) -> [Waypoint] {
        func stop(_ endpoint: AskEndpoint) -> Waypoint { waypoint(endpoint, currentLocation: currentLocation, makeCurrent: makeCurrent) }
        var stops = [stop(trip.from)]
        for via in trip.stops ?? [] {
            var waypoint = stop(via)
            if let minutes = via.minutes { waypoint.timeConstraint = WaypointTimeConstraint(mode: .departAfter, dwellTime: minutes) }
            stops.append(waypoint)
        }
        var destination = stop(trip.to)
        if trip.time?.mode == "arriveBy", let at = trip.time?.at { destination.timeConstraint = WaypointTimeConstraint(mode: .arriveBy, time: at) }
        stops.append(destination)
        return stops
    }

    private static let plainTransit: Set<String> = ["transit", "transitWalking"]

    private static func isKind(_ trip: TripOption, _ kind: String) -> Bool {
        let type = TripType.of(trip.segments.map(\.typeSegment))
        switch kind {
        case "transit": return type.iconMode == "transit"
        case "biking": return type.key == "cycling"
        default: return type.key == kind
        }
    }

    private static func lines(_ trip: TripOption) -> [String] {
        trip.segments.compactMap { $0.mode == "transit" ? $0.lineName : nil }
    }

    /// `proposedTrip`: among trips riding the same lines (or all), the best-ranked plain transit trip for transit, else
    /// one of its kind, else the first.
    static func proposedTrip(_ trips: [TripOption], kind: String, lines wanted: [String] = []) -> TripOption? {
        let ranked = TripDisplay.byRank(trips, rank: \.rank)
        let sameLines = ranked.filter { !wanted.isEmpty && lines($0) == wanted }
        let pool = sameLines.isEmpty ? ranked : sameLines
        let plain = kind == "transit" ? pool.first { plainTransit.contains(TripType.of($0.segments.map(\.typeSegment)).key) } : nil
        return plain ?? pool.first { isKind($0, kind) } ?? pool.first
    }
}
