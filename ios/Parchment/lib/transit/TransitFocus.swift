import Foundation
import ParchmentKit

/// The web's `lib/transit/transit-focus.ts`: the lines each leg of a transit trip rides and the vehicles the rider is
/// actually catching. Ids arrive as `feedId_localId` from the planner and bare from the realtime feed, and only agree
/// once the prefix is off.
nonisolated enum TransitFocus {
    struct Stop: Equatable, Sendable {
        var stopId: String
        var name: String
        var point: Coordinates
    }

    struct Leg: Equatable, Sendable {
        var segmentIndex: Int
        var feedId: String
        /// The leg's line plus its interchangeable alternates.
        var routeIds: [String]
        /// The run the rider is booked on, nil until something can name it.
        var tripId: String?
        /// `#rrggbb`, or nil for a feed that publishes none.
        var color: String?
        /// Every stop the leg calls at, ends included.
        var stops: [Stop] = []
        /// The line's own names, for its bullet where nothing curated one.
        var shortName: String?
        var longName: String?
    }

    /// The transit legs. A route with no feed prefix is dropped: lighting the wrong agency's line is worse than none.
    static func legs(_ segments: [TimelineSegment]) -> [Leg] {
        segments.enumerated().compactMap { index, segment in
            guard segment.mode == "transit", let td = segment.transitDetails,
                  let routeId = td["route"]?["id"]?.stringValue?.nilIfEmpty
            else { return nil }
            let (feedId, localId) = TransitAlerts.splitFeedId(routeId)
            guard !feedId.isEmpty, !localId.isEmpty else { return nil }
            let alternates = (td["routeOptions"]?.arrayValue ?? []).compactMap { local($0["id"]?.stringValue) }
            let color = (td["route"]?["color"]?.stringValue ?? td["color"]?.stringValue)?.nilIfEmpty.map(TravelMode.routeHex)
            let stops = (td["stops"]?.arrayValue ?? []).compactMap { s -> Stop? in
                guard let id = local(s["id"]?.stringValue), let lat = s["location"]?["lat"]?.numberValue,
                      let lng = s["location"]?["lng"]?.numberValue, lat.isFinite, lng.isFinite else { return nil }
                return Stop(stopId: id, name: s["name"]?.stringValue ?? "", point: Coordinates(lat: lat, lng: lng))
            }
            return Leg(segmentIndex: index, feedId: feedId, routeIds: unique([localId] + alternates),
                       tripId: local(td["trip"]?["id"]?.stringValue), color: color, stops: stops,
                       shortName: td["route"]?["shortName"]?.stringValue ?? td["shortName"]?.stringValue,
                       longName: td["route"]?["longName"]?.stringValue)
        }
    }

    /// The legs' lines grouped by the feed that publishes them, in leg order.
    static func routeIdsByFeed(_ legs: [Leg]) -> [(feedId: String, routeIds: [String])] {
        var out: [(feedId: String, routeIds: [String])] = []
        for leg in legs {
            if let i = out.firstIndex(where: { $0.feedId == leg.feedId }) {
                out[i].routeIds = unique(out[i].routeIds + leg.routeIds)
            } else {
                out.append((leg.feedId, leg.routeIds))
            }
        }
        return out
    }

    /// GTFS-RT prefixes a vehicle's trip with its own feed; the boards do not.
    static func localTripId(_ vehicle: TransitVehiclePosition) -> String? {
        guard let trip = vehicle.tripId?.nilIfEmpty else { return nil }
        let prefix = "\(vehicle.feedId)_"
        return trip.hasPrefix(prefix) ? String(trip.dropFirst(prefix.count)) : trip
    }

    /// The vehicles the rider is catching, matched by each leg's run. Empty when no leg can be matched: the whole line
    /// is not the fallback, since it hides the rider's train among the rest.
    static func yourVehicleIds(_ legs: [Leg], _ vehicles: [TransitVehiclePosition]) -> Set<String> {
        var wanted: [String: [String]] = [:]
        for leg in legs { if let trip = leg.tripId { wanted[leg.feedId, default: []].append(trip) } }
        guard !wanted.isEmpty else { return [] }
        return Set(vehicles.filter { v in
            guard let full = v.tripId, let local = localTripId(v) else { return false }
            return wanted[v.feedId]?.contains { sameRun($0, local) || sameRun($0, full) } == true
        }.map(\.vehicleId))
    }

    /// A timetable run id (`{date}_{time}_{feed}_{trip}`, or a bare trip) and a vehicle's trip name the same run; NYC
    /// subway realtime drops the timetable's shape suffix (`054550_A..S` for `054550_A..S57R`).
    static func sameRun(_ timetableTripId: String, _ vehicleTripId: String) -> Bool {
        let run = withoutShape(timetableTripId), vehicle = withoutShape(vehicleTripId)
        return run == vehicle || run.hasSuffix("_\(vehicle)")
    }

    private static func withoutShape(_ id: String) -> String {
        id.replacingOccurrences(of: #"(\.\.[NS])[0-9A-Z]*$"#, with: "$1", options: .regularExpression)
    }

    private static func local(_ id: String?) -> String? {
        id?.nilIfEmpty.flatMap { TransitAlerts.splitFeedId($0).localId.nilIfEmpty }
    }

    private static func unique(_ ids: [String]) -> [String] {
        ids.reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } }
    }
}
