import Foundation
import ParchmentKit

// The web's lib/directions/trip-response.ts and trips-response.ts: the planner's scored candidates as the trips the UI shows.
// Decoding is lenient: a field that's missing or the wrong type reads as absent, and every segment keeps its raw object.

enum TripResponse {
    typealias Object = [String: JSONValue]

    /// One scored candidate as the trip the UI shows; `places` holds each stop's place, by index.
    static func mapCandidate(_ candidate: Object, index: Int, places: [Place?] = [], now: Date = .now) -> TripOption {
        let trip = candidate.obj("trip") ?? [:]
        let stats = trip.obj("tripStats")
        let segments = trip.list("segments")
        let first = segments.first
        let rank = candidate.num("rank").map { Int($0) } ?? index + 1
        let start = date(trip.str("earliestStartTime"), fallback: now)
        let requestId = trip.str("requestId")?.nilIfEmpty ?? "trip-\(Int64(now.timeIntervalSince1970 * 1000))"
        let cost = stats?.obj("totalCost").flatMap { c -> CurrencyAmount? in
            guard let value = c.num("value"), value != 0 else { return nil }
            return CurrencyAmount(amount: value, currency: c.str("currency") ?? "USD")
        }
        return TripOption(
            id: "\(requestId)-\(index)",
            mode: TravelMode.canonical(first?.str("mode") ?? "walking"),
            vehicleType: first?.obj("vehicle")?.str("type") ?? "walking",
            totalDuration: stats?.num("totalDuration") ?? 0,
            totalDistance: stats?.num("totalDistance") ?? 0,
            segments: withLegEndPlaces(flatten(segments, now: now), places: places),
            startTime: start,
            endTime: date(trip.str("latestEndTime"), fallback: start),
            isRecommended: rank == 1,
            rank: rank,
            cost: cost,
            co2Emissions: stats?.num("totalCo2"),
            departureProfile: trip["departureProfile"],
            vehicleInHand: trip["vehicleInHand"]
        )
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

    /// A trip in the web's `TripOption` shape, as a snapshot or a saved trip holds it. Its segments carry their transit
    /// details on top; a copy this app wrote keeps the planner's `details` too.
    nonisolated static func stored(_ trip: Object, now: Date = .now) -> TripOption? {
        guard let id = trip.str("id"), let start = trip.str("startTime").flatMap(ISODate.parse) else { return nil }
        let segments = trip.list("segments").enumerated().map { i, seg -> TimelineSegment in
            var raw = seg
            if raw.obj("details") == nil {
                var details: Object = [:]
                if let td = seg["transitDetails"], td.objectValue != nil { details["transitDetails"] = td }
                if let shared = seg["sharedMobilityDetails"], shared.objectValue != nil { details["sharedMobilityDetails"] = shared }
                raw["details"] = .object(details)
            }
            var mapped = mapSegment(raw, id: seg.str("id") ?? "segment-\(i)", legIndex: seg.num("legIndex").map { Int($0) } ?? 0, now: now)
            if mapped.transitDetails == nil {
                mapped.lineName = seg.str("lineName")
                mapped.lineColor = seg.str("lineColor")
                mapped.lineTextColor = seg.str("lineTextColor")
                mapped.lineLongName = seg.str("lineLongName")
                mapped.headsign = seg.str("headsign")
                mapped.directionLabel = seg.str("directionLabel")
                mapped.routeType = seg.str("routeType")
            }
            return mapped
        }
        let summary = trip.obj("summary")
        let cost = trip.obj("cost")?.obj("total")
        let rank = trip.num("rank").map { Int($0) } ?? 1
        return TripOption(
            id: id,
            mode: TravelMode.canonical(trip.str("mode") ?? segments.first?.mode ?? "walking"),
            vehicleType: trip.str("vehicleType") ?? "walking",
            totalDuration: summary?.num("totalDuration") ?? trip.num("totalDuration") ?? 0,
            totalDistance: summary?.num("totalDistance") ?? trip.num("totalDistance") ?? 0,
            segments: segments,
            startTime: start,
            endTime: date(trip.str("endTime"), fallback: start),
            isRecommended: trip["isRecommended"]?.boolValue ?? (rank == 1),
            rank: rank,
            cost: cost.flatMap { c in c.num("amount").flatMap { $0 != 0 ? CurrencyAmount(amount: $0, currency: c.str("currency") ?? "USD") : nil } },
            co2Emissions: trip.num("co2Emissions"),
            departureProfile: trip["departureProfile"].flatMap { $0 == .null ? nil : $0 },
            vehicleInHand: trip["vehicleInHand"].flatMap { $0 == .null ? nil : $0 }
        )
    }

    nonisolated private static func date(_ text: String?, fallback: Date) -> Date {
        text.flatMap(ISODate.parse) ?? fallback
    }

    /// A server geometry: `{ lat, lng }` points.
    nonisolated static func coordinates(_ value: JSONValue?) -> [Coordinates] {
        (value?.arrayValue ?? []).compactMap { point in
            guard let lat = point["lat"]?.numberValue, let lng = point["lng"]?.numberValue else { return nil }
            return Coordinates(lat: lat, lng: lng)
        }
    }

    nonisolated private static func mapSegment(_ seg: Object, id: String, legIndex: Int, now: Date) -> TimelineSegment {
        let mode = seg.str("mode") ?? "walking"
        let details = seg.obj("details")
        let td = details?.obj("transitDetails")
        let route = td?.obj("route")
        let start = date(seg.str("startTime"), fallback: now)
        return TimelineSegment(
            id: id,
            legIndex: legIndex,
            mode: TravelMode.canonical(mode),
            vehicleType: seg.obj("vehicle")?.str("type") ?? mode,
            startTime: start,
            endTime: date(seg.str("endTime"), fallback: start),
            duration: seg.num("duration") ?? 0,
            distance: seg.num("distance") ?? 0,
            waitSeconds: seg.num("waitSeconds"),
            geometry: coordinates(seg["geometry"]),
            ownership: seg.str("ownership") ?? "personal",
            sharedMobilityDetails: details?["sharedMobilityDetails"].flatMap { $0.objectValue == nil ? nil : $0 },
            lineName: td.flatMap { $0.str("shortName")?.nilIfEmpty ?? route?.str("shortName")?.nilIfEmpty ?? route?.str("longName") },
            lineColor: td.flatMap { $0.str("color")?.nilIfEmpty ?? route?.str("color") },
            lineTextColor: td.flatMap { $0.str("textColor")?.nilIfEmpty ?? route?.str("textColor") },
            lineLongName: route?.str("longName"),
            headsign: td.flatMap { $0.str("headsign")?.nilIfEmpty ?? $0.obj("trip")?.str("headsign") },
            directionLabel: td?.str("directionLabel"),
            routeType: route?.str("type"),
            transitDetails: td.map(JSONValue.object),
            end: seg.obj("end").map(JSONValue.object),
            raw: seg
        )
    }

    /// Multimodal segments flatten into their parts.
    private static func flatten(_ segments: [Object], now: Date) -> [TimelineSegment] {
        segments.flatMap { segment -> [TimelineSegment] in
            let index = segment.num("segmentIndex").map { Int($0) } ?? 0
            let leg = segment.num("legIndex").map { Int($0) } ?? 0
            let parts = segment.obj("details")?.list("multimodalSegments") ?? []
            if parts.isEmpty { return [mapSegment(segment, id: "segment-\(index)", legIndex: leg, now: now)] }
            return parts.enumerated().map { i, part in
                mapSegment(part, id: "segment-\(index)-\(i)", legIndex: part.num("legIndex").map { Int($0) } ?? leg, now: now)
            }
        }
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
