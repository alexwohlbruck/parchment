import Foundation

/// A search result as the watch lists it (31e): a name, a point and a word about what it is.
public nonisolated struct WatchSearchResult: Codable, Hashable, Sendable, Identifiable {
    public var id: String
    public var title: String
    /// The address or category the server sends with it.
    public var detail: String?
    public var coordinates: Coordinates

    public init(id: String, title: String, detail: String? = nil, coordinates: Coordinates) {
        self.id = id
        self.title = title
        self.detail = detail
        self.coordinates = coordinates
    }

    /// "1.2 km · Café", leaving out what isn't known.
    public func line(from here: Coordinates?, units: UnitSystem) -> String? {
        let distance = here.map { DistanceFormat.format(meters: coordinates.meters(to: $0), units: units) }
        let parts = [distance, detail].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    public var destination: WatchDestination { WatchDestination(name: title, coordinates: coordinates) }
}

/// The quick categories under Recents: the phone's first eight browse shortcuts (12b, 31o), then Trails (31n).
public nonisolated struct WatchCategory: Hashable, Sendable, Identifiable {
    public static let trailsId = "group/trails"
    public var id: String
    public var labelKey: String
    public var symbol: String

    public static let quick: [WatchCategory] = [
        .init(id: "amenity/restaurant", labelKey: "palette.commands.search.commonCategories.restaurants", symbol: "fork.knife"),
        .init(id: "group/coffee_shop", labelKey: "palette.commands.search.commonCategories.coffee", symbol: "cup.and.saucer.fill"),
        .init(id: "amenity/fuel", labelKey: "palette.commands.search.commonCategories.gas", symbol: "fuelpump.fill"),
        .init(id: "group/groceries", labelKey: "palette.commands.search.commonCategories.groceries", symbol: "cart.fill"),
        .init(id: "amenity/fast_food", labelKey: "palette.commands.search.commonCategories.fastFood", symbol: "takeoutbag.and.cup.and.straw.fill"),
        .init(id: "amenity/parking", labelKey: "palette.commands.search.commonCategories.parking", symbol: "parkingsign"),
        .init(id: "group/pharmacies", labelKey: "palette.commands.search.commonCategories.pharmacy", symbol: "cross.case.fill"),
        .init(id: "tourism/hotel", labelKey: "palette.commands.search.commonCategories.hotels", symbol: "bed.double.fill"),
        .init(id: WatchCategory.trailsId, labelKey: "search.categories.trails", symbol: "figure.hiking"),
    ]
}

/// The watch's search (31e): `GET /search` as the user types, `POST /search/category` for a category.
public enum WatchSearchService {
    public static let maxResults = 8
    /// Results within about this far of the user.
    static let radius = 10_000
    /// A category searches this box around the user.
    static let categorySpan = 0.03

    private struct Suggestion: Decodable {
        var id: String
        var title: String?
        var description: String?
        var lat: Double?
        var lng: Double?
    }

    private struct Suggestions: Decodable {
        var results: [LenientElement<Suggestion>]
    }

    private struct CategoryBody: Encodable {
        struct Bounds: Encodable { var north, south, east, west: Double }
        var presetId: String
        var bounds: Bounds
        var maxResults: Int
    }

    private struct CategoryPlace: Decodable {
        struct Value<T: Decodable>: Decodable { var value: T }
        struct Geometry: Decodable { var center: Coordinates }
        var id: String
        var name: Value<String>?
        var geometry: Value<Geometry>?
        var placeType: Value<String>?
        /// A hiking route's length and climb (31n), metres; trailheads have none.
        var trail: Value<Trail>?
    }

    private struct Trail: Decodable {
        var length: Double?
        var ascent: Double?
    }

    private struct CategoryResults: Decodable {
        var results: [LenientElement<CategoryPlace>]
    }

    public static func search(_ query: String, near here: Coordinates, api: ApiClient) async throws -> [WatchSearchResult] {
        let response: Suggestions = try await api.get("/search", query: [
            "q": query, "lat": String(here.lat), "lng": String(here.lng), "radius": String(radius), "autocomplete": "true",
        ])
        let results = response.results.compactMap(\.value).compactMap { item -> WatchSearchResult? in
            guard let lat = item.lat, let lng = item.lng, let title = item.title?.nilIfEmpty else { return nil }
            return WatchSearchResult(id: item.id, title: title, detail: item.description?.nilIfEmpty, coordinates: Coordinates(lat: lat, lng: lng))
        }
        return Array(results.prefix(maxResults))
    }

    public static func category(_ category: WatchCategory, near here: Coordinates, units: UnitSystem = .device(),
                                api: ApiClient) async throws -> [WatchSearchResult] {
        let body = CategoryBody(presetId: category.id,
                                bounds: .init(north: here.lat + categorySpan, south: here.lat - categorySpan,
                                              east: here.lng + categorySpan, west: here.lng - categorySpan),
                                maxResults: maxResults)
        let response: CategoryResults = try await api.post("/search/category", body: body)
        let label = t(category.labelKey)
        let results = response.results.compactMap(\.value).compactMap { place -> WatchSearchResult? in
            guard let name = place.name?.value.nilIfEmpty, let center = place.geometry?.value.center else { return nil }
            let trail = place.trail.map { trailText(length: $0.value.length, ascent: $0.value.ascent, units: units) }
            let detail = trail?.nilIfEmpty ?? (category.id == WatchCategory.trailsId ? place.placeType?.value.nilIfEmpty : nil) ?? label
            return WatchSearchResult(id: place.id, title: name, detail: detail, coordinates: center)
        }
        return Array(results.sorted { $0.coordinates.meters(to: here) < $1.coordinates.meters(to: here) }.prefix(maxResults))
    }

    /// *4.2 km · ↑ 320 m*: a trail's length and climb.
    static func trailText(length: Double?, ascent: Double?, units: UnitSystem) -> String {
        [length.map { DistanceFormat.format(meters: $0, units: units) },
         ascent.map { "↑ " + DistanceFormat.elevation($0, metric: units == .metric) }].compactMap { $0 }.joined(separator: " · ")
    }
}
