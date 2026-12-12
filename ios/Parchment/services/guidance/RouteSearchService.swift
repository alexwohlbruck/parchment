import Foundation
import ParchmentKit

/// A place found along the route ahead.
nonisolated struct AheadResult: Decodable, Sendable, Identifiable {
    var place: Place
    /// Metres ahead along the route.
    var alongDistance: Double
    /// Extra seconds stopping there adds, when it could be routed.
    var detourSeconds: Double?

    var id: String { place.id }
}

/// Searching around the route mid-trip (`route-search.service.ts`, `parking.service.ts`).
final class RouteSearchService {
    static let shared = RouteSearchService()

    private let api: ApiClient
    private let search: SearchService

    init(api: ApiClient = .shared, search: SearchService = .shared) {
        self.api = api
        self.search = search
    }

    private struct AheadBody: Encodable {
        var route: [Coordinates]
        var mode: String
        var query: String?
        var categories: [String]?
    }

    private struct AheadResponse: Decodable {
        var results: LenientList<AheadResult>
    }

    /// `POST /search/along-route`: places on or near the line still ahead.
    func ahead(route: [Coordinates], mode: String, query: String? = nil, categories: [String]? = nil) async throws -> [AheadResult] {
        let body = AheadBody(route: route, mode: TravelMode.canonical(mode), query: query?.nilIfEmpty, categories: categories)
        return (try await api.post("/search/along-route", body: body) as AheadResponse).results.items
    }

    private var alongRouteCategories: AlongRouteCategories?

    /// `GET /search/along-route/categories`, once per launch.
    func categories() async throws -> AlongRouteCategories {
        if let alongRouteCategories { return alongRouteCategories }
        let fetched: AlongRouteCategories = try await api.get("/search/along-route/categories")
        alongRouteCategories = fetched
        return fetched
    }

    /// Places of `presetId` within `radius` metres of `center`, nearest first.
    func near(presetId: String, center: Coordinates, radius: Double) async throws -> [Place] {
        let dLat = radius / GeoLine.metersPerDegree
        let dLng = radius / (GeoLine.metersPerDegree * cos(center.lat * .pi / 180))
        let bounds = MapBounds(north: center.lat + dLat, south: center.lat - dLat, east: center.lng + dLng, west: center.lng - dLng)
        return try await search.searchByCategory(.init(presetId: presetId, bounds: bounds, maxResults: 25, sort: "distance")).results
    }
}
