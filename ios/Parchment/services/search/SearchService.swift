import Foundation
import ParchmentKit

/// The search endpoints, as `services/search/search.service.ts` calls them. Cancelling the calling task cancels the
/// request.
final class SearchService {
    static let shared = SearchService()

    static let radius = 10_000
    static let textMaxResults = 100
    static let categoryPageSize = 30
    static let brandMaxResults = 100

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    /// Suggestions as the user types (`getAutocomplete`).
    func autocomplete(_ query: String, near center: Coordinates) async throws -> AutocompleteResponse {
        try await api.get("/search", query: [
            "q": query, "lat": String(center.lat), "lng": String(center.lng),
            "radius": String(Self.radius), "autocomplete": "true",
        ])
    }

    /// What the device can find with no server (`searchLocally`): a typed point, then saved and recent places, then the
    /// saved areas' places, minus ids already listed.
    func searchLocally(_ query: String, near center: Coordinates, saved: [LocalSearch.SavedPlace], recents: [RecentPlaceEntry],
                       limit: Int = LocalSearch.limit) async -> [AutocompleteResult] {
        let dotted = LocalSearch.parseWhat3words(query)
        if let words = dotted ?? LocalSearch.parseSpacedWhat3words(query),
           let point = try? await WhatFreeWordsService.shared.encoder().coordinates(words),
           dotted != nil || LocalSearch.isNearMap(point, center) {
            return [LocalSearch.what3wordsResult(words, at: point)]
        }
        var results = LocalSearch.autocomplete(query, saved: saved, recents: recents, center: center, limit: limit)
        if results.first?.id.hasPrefix("coords/") == true { return results }
        guard results.count < limit, OfflineEngine.hasRegions else { return results }
        let listed = Set(results.map(\.id))
        let found = await OfflineEngine.shared.search(query, near: center, limit: limit)
        results += found.map(PackagePlaceMapping.result).filter { !listed.contains($0.id) }
        return Array(results.prefix(limit))
    }

    /// A committed text search (`fullSearch`).
    func search(_ query: String, near center: Coordinates) async throws -> SearchResponse {
        try await api.get("/search", query: [
            "q": query, "lat": String(center.lat), "lng": String(center.lng),
            "radius": String(Self.radius), "maxResults": String(Self.textMaxResults), "autocomplete": "false",
        ])
    }

    struct CategoryRequest: Encodable {
        var presetId: String
        var bounds: MapBounds?
        var maxResults = SearchService.categoryPageSize
        var offset = 0
        var sort: String?
        var filter: [String: FilterValue]?
        var tags: [String: String]?
    }

    func searchByCategory(_ request: CategoryRequest) async throws -> CategorySearchResponse {
        try await api.post("/search/category", body: request)
    }

    struct BrandRequest: Encodable {
        var brandKey: String
        var brandName: String?
        var bounds: MapBounds?
        var lat: Double
        var lng: Double
        var maxResults = SearchService.brandMaxResults
    }

    func searchByBrand(_ request: BrandRequest) async throws -> BrandSearchResponse {
        try await api.post("/search/brand", body: request)
    }

    private struct CategoriesResponse: Decodable {
        var categories: LenientList<CategoryResult>
    }

    /// Category names and icons (`fetchCategories`).
    func categories() async throws -> [CategoryResult] {
        (try await api.get("/search/categories", query: ["maxResults": "1000"]) as CategoriesResponse).categories.items
    }
}
