import Foundation
import ParchmentKit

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

    private nonisolated struct ResolvedRoute: Decodable {
        var feedId: String?
        var routeId: String?
    }

    private static var resolved: [String: (feedId: String, routeId: String)?] = [:]

    /// `resolveRouteRef`: the line a map bullet names, or nil when no feed claims it there. A "no such route" answer
    /// is cached per bullet; a request that got no answer is asked again next time.
    static func resolveRoute(_ ref: PortolanRouteRef, api: ApiClient = .shared) async -> (feedId: String, routeId: String)? {
        if let cached = resolved[ref.key] { return cached }
        var query = ["routeId": ref.routeId, "lat": String(ref.lat), "lng": String(ref.lng)]
        query["mode"] = ref.mode
        let answer: (feedId: String, routeId: String)?
        do {
            let route: ResolvedRoute = try await api.get("/transit/resolve-route", query: query)
            answer = route.feedId.flatMap { feed in
                route.routeId.flatMap { feed.isEmpty || $0.isEmpty ? nil : (feedId: feed, routeId: $0) }
            }
        } catch ApiError.status {
            answer = nil
        } catch {
            return nil
        }
        resolved[ref.key] = .some(answer)
        return answer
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
