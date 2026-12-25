import Foundation
import ParchmentKit

// The web's lib/directions/trips-response.ts: the plan as the panel lists it, each leg ending at its stop's place.

extension TripResponse {
    /// One scored candidate, with `places` holding each stop's place, by index.
    static func mapCandidate(_ candidate: Object, index: Int, places: [Place?], now: Date = .now) -> TripOption {
        var trip = mapCandidate(candidate, index: index, now: now)
        trip.segments = withLegEndPlaces(trip.segments, places: places)
        return trip
    }

    /// The planner's answer for `waypoints`, as the trips the panel lists.
    static func tripsResponse(_ data: JSONValue, waypoints: [Waypoint], now: Date = .now) -> TripsResponse {
        let root = data.objectValue ?? [:]
        let candidates = root.list("trips")
        let places = waypoints.map(\.place)
        let serverWaypoints = root.obj("request")?.list("waypoints") ?? []
        let firstTrip = candidates.first?.obj("trip")
        return TripsResponse(
            trips: candidates.enumerated().map { mapCandidate($1, index: $0, places: places, now: now) },
            waypoints: waypoints.enumerated().compactMap { i, wp in
                guard let point = wp.point else { return nil }
                let serverLabel = i < serverWaypoints.count ? serverWaypoints[i].str("label") : nil
                return PlannedWaypoint(
                    id: "wp-\(i)",
                    coordinate: point,
                    name: wp.place.map(SearchResults.name)?.nilIfEmpty ?? serverLabel ?? "",
                    place: wp.place
                )
            },
            earliestStart: date(firstTrip?.str("earliestStartTime"), fallback: now),
            latestEnd: date(firstTrip?.str("latestEndTime"), fallback: now.addingTimeInterval(3600)),
            metadata: root["metadata"]
        )
    }

    /// Gives each leg's last segment the place of the stop it ends at, which the planner only knows by coordinates.
    private static func withLegEndPlaces(_ segments: [TimelineSegment], places: [Place?]) -> [TimelineSegment] {
        segments.enumerated().map { i, seg in
            let placeIndex = seg.legIndex + 1
            guard placeIndex >= 0, placeIndex < places.count, let place = places[placeIndex],
                  DirectionsUrl.shareableWaypointId(place.id) != nil
            else { return seg }
            let lastOfLeg = i + 1 >= segments.count || segments[i + 1].legIndex != seg.legIndex
            let hasPlace = seg.end?["place"].map { $0 != .null } ?? false
            guard lastOfLeg, !hasPlace, let encoded = try? JSONValue.encoding(place) else { return seg }
            var updated = seg
            var end = seg.end?.objectValue ?? [:]
            end["place"] = encoded
            updated.end = .object(end)
            return updated
        }
    }
}

private extension Dictionary where Key == String, Value == JSONValue {
    nonisolated func obj(_ key: String) -> [String: JSONValue]? { self[key]?.objectValue }
    nonisolated func str(_ key: String) -> String? { self[key]?.stringValue }
    nonisolated func num(_ key: String) -> Double? { self[key]?.numberValue }
    nonisolated func list(_ key: String) -> [[String: JSONValue]] { (self[key]?.arrayValue ?? []).compactMap(\.objectValue) }
}
