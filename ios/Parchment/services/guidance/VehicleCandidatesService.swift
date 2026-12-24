import Foundation
import ParchmentKit

/// `GET /transit/boarding-candidates` (`vehicle-candidates.service.ts`): the runs a rider may board on a ride in place of
/// the planned one.
final class VehicleCandidatesService {
    static let shared = VehicleCandidatesService()

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    private struct Response: Decodable {
        struct Candidate: Decodable {
            struct Route: Decodable {
                var shortName: String?
                var longName: String?
                var color: String?
                var textColor: String?
                var type: FlexibleType?
            }

            struct Call: Decodable {
                var stopId: String
                var time: String
            }

            struct Position: Decodable {
                var lat: Double
                var lng: Double
                var at: String
                var stopId: String?
                var status: String?
                var estimated: Bool?
            }

            var tripId: String
            var route: Route
            var headsign: String?
            var departureTime: String
            var scheduledDepartureTime: String?
            var realTime: Bool?
            var calls: [Call]
            var position: Position?
        }

        var stops: [String]
        var candidates: [Candidate]
    }

    /// The route type as a GTFS number or the planner's name.
    private enum FlexibleType: Decodable {
        case number(Int), name(String)

        init(from decoder: Decoder) throws {
            let container = try decoder.singleValueContainer()
            if let n = try? container.decode(Int.self) { self = .number(n) } else { self = .name(try container.decode(String.self)) }
        }

        var planner: String {
            switch self {
            case .number(let n): RouteType.plannerType(n)
            case .name(let name): name
            }
        }
    }

    static func stopStatus(_ wire: String?) -> VehicleStopStatus? {
        switch wire {
        case "STOPPED_AT": .stoppedAt
        case "INCOMING_AT": .incomingAt
        case "IN_TRANSIT_TO": .inTransitTo
        default: nil
        }
    }

    /// The candidate runs for `ride`, or nil when it can't be looked up; `earliestMs` widens the search earlier.
    func candidates(for segment: TimelineSegment, earliestMs: Double? = nil) async -> CandidateSet? {
        let ride = TransitSegmentInput(segment)
        let stops = (ride.intermediateStops + [ride.arrivalStop].compactMap { $0 }).compactMap { $0.id?.nilIfEmpty }
        guard let stopId = ride.departureStop?.id?.nilIfEmpty, !stops.isEmpty, let start = ride.startMs, let end = ride.endMs else { return nil }
        let iso = { (ms: Double) in ISODate.format(Date(timeIntervalSince1970: ms / 1000)) }
        var routes: [String] = []
        for name in [ride.lineName].compactMap({ $0 }) + ride.routeOptions where !name.isEmpty && !routes.contains(name) { routes.append(name) }
        var query = ["stopId": stopId, "stops": stops.joined(separator: ","), "departure": iso(start), "arrival": iso(end),
                     "routes": routes.joined(separator: ",")]
        if let direction = DepartureBoard.Leg(segment).directionId { query["directionId"] = direction }
        if let earliestMs { query["earliest"] = iso(earliestMs) }
        guard let data: Response = try? await api.get("/transit/boarding-candidates", query: query) else { return nil }
        let ms = { (text: String) in ISODate.parse(text).map { $0.timeIntervalSince1970 * 1000 } }
        return CandidateSet(candidates: data.candidates.compactMap { c in
            guard let departure = ms(c.departureTime) else { return nil }
            return VehicleCandidate(
                tripId: c.tripId, line: c.route.shortName?.nilIfEmpty ?? c.route.longName ?? "", color: c.route.color,
                textColor: c.route.textColor, routeType: c.route.type?.planner, headsign: c.headsign, departureMs: departure,
                scheduledMs: c.scheduledDepartureTime.flatMap(ms), realTime: c.realTime,
                calls: c.calls.compactMap { call in ms(call.time).map { VehicleCall(stop: call.stopId, timeMs: $0) } },
                position: c.position.flatMap { p in
                    ms(p.at).map {
                        VehicleFix(position: Coordinates(lat: p.lat, lng: p.lng), atMs: $0, stop: p.stopId, status: Self.stopStatus(p.status),
                                   estimated: p.estimated == true)
                    }
                }
            )
        }, known: data.stops)
    }
}
