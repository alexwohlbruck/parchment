import Foundation

/// `transit-routes.service.ts`: a line, which of its stops are served now, and one run's calls.
enum TransitRoutesService {
    private nonisolated struct TripStops: Decodable {
        var stops: [TripStopTime]

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            stops = c.lenientArray(TripStopTime.self, .stops)
        }

        enum CodingKeys: CodingKey { case stops }
    }

    static func routeDetail(feedId: String, routeId: String, api: ApiClient = .shared) async throws -> TransitRouteDetail {
        try await api.get("/transit/route-detail", query: ["feedId": feedId, "routeId": routeId])
    }

    static func serviceAtStops(feedId: String, stopIds: [String], api: ApiClient = .shared) async throws -> ServiceAtStops {
        try await api.get("/transit/service-at-stops", query: ["feedId": feedId, "stopIds": stopIds.joined(separator: ",")])
    }

    static func tripStops(feedId: String, tripId: String, api: ApiClient = .shared) async throws -> [TripStopTime] {
        let response: TripStops = try await api.get("/transit/trip-stops", query: ["feedId": feedId, "tripId": tripId])
        return response.stops
    }
}
