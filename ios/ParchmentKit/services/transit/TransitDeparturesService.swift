import Foundation

/// `transit-departures.service.ts`: the boards within 50 m of a point, from a time on.
public enum TransitDeparturesService {
    private nonisolated struct Board: Decodable {
        var departures: [NearbyDeparture]

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            departures = c.lenientArray(NearbyDeparture.self, .departures)
        }

        enum CodingKeys: CodingKey { case departures }
    }

    public static func near(_ point: Coordinates, n: Int, from: Date, api: ApiClient = .shared) async throws -> [NearbyDeparture] {
        let boards: [LenientElement<Board>] = try await api.get("/transit/departures", query: [
            "lat": String(point.lat), "lng": String(point.lng), "radius": "50", "n": String(n), "time": ISODate.format(from),
        ])
        return boards.compactMap(\.value).flatMap(\.departures)
    }

    /// `nextRunAfter`: the next run of the leg's line (or an interchangeable one) from its stop at or after `min`, never cancelled.
    public static func nextRun(_ leg: DepartureBoard.Leg, after min: Double, api: ApiClient = .shared) async -> Double? {
        guard let stop = leg.stop,
              let all = try? await near(stop, n: 20, from: Date(timeIntervalSince1970: min / 1000), api: api)
        else { return nil }
        return all.filter { leg.names.contains($0.route?.shortName ?? "") && !$0.cancelled
            && (leg.directionId == nil || $0.directionId == leg.directionId) }
            .compactMap(\.ms).filter { $0 >= min }.min()
    }
}

/// One run on a nearby board (`/transit/departures`).
public nonisolated struct NearbyDeparture: Decodable, Equatable, Sendable {
    public nonisolated struct Route: Decodable, Equatable, Sendable { public var shortName: String? }

    public var tripId: String?
    public var route: Route?
    public var headsign: String?
    public var directionId: String?
    public var departureTime: String?
    public var scheduledDepartureTime: String?
    public var realTime: Bool
    public var cancelled: Bool
    public var delay: Double?

    public var ms: Double? { departureTime.flatMap(ISODate.parse).map { $0.timeIntervalSince1970 * 1000 } }

    public init(tripId: String? = nil, shortName: String?, headsign: String? = nil, directionId: String? = nil, departureTime: String?,
                scheduledDepartureTime: String? = nil, realTime: Bool = false, cancelled: Bool = false, delay: Double? = nil) {
        self.tripId = tripId
        route = Route(shortName: shortName)
        self.headsign = headsign
        self.directionId = directionId
        self.departureTime = departureTime
        self.scheduledDepartureTime = scheduledDepartureTime
        self.realTime = realTime
        self.cancelled = cancelled
        self.delay = delay
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        tripId = c.lenient(String.self, .tripId) ?? c.lenient([String: String].self, .trip)?["id"]
        route = c.lenient(Route.self, .route)
        headsign = c.lenient(String.self, .headsign)
        directionId = c.lenient(String.self, .directionId) ?? c.lenient(Int.self, .directionId).map(String.init)
        departureTime = c.lenient(String.self, .departureTime)
        scheduledDepartureTime = c.lenient(String.self, .scheduledDepartureTime)
        realTime = c.lenient(Bool.self, .realTime) ?? false
        cancelled = c.lenient(Bool.self, .cancelled) ?? false
        delay = c.lenient(Double.self, .delay)
    }

    private enum CodingKeys: String, CodingKey {
        case tripId, trip, route, headsign, directionId, departureTime, scheduledDepartureTime, realTime, cancelled, delay
    }
}
