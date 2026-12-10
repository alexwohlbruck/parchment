import Foundation
import ParchmentKit

/// Mirrors `server/src/types/search.types.ts` and the response shapes in `web/src/services/search/search.service.ts`.
/// Decoding is lenient: an unknown result type is skipped, as the web ignores it.

nonisolated enum SearchResultType: String, Codable, Sendable, Equatable {
    case bookmark, place, category, brand
    case currentLocation = "current_location"
    case transitRoute = "transit_route"
    case transitStop = "transit_stop"

    /// The types the client opens as a place (`PlaceSearchResultType`).
    var opensPlace: Bool { self == .place || self == .transitRoute || self == .transitStop }
}

nonisolated struct BrandSearchMeta: Codable, Sendable, Equatable {
    var brandKey: String
    var name: String
    var wikidata: String?
    var locationCount: Double?
    var category: String?
    var logoUrl: String?
    var lat: Double?
    var lng: Double?
}

nonisolated struct TransitLineRef: Codable, Sendable, Equatable {
    var feedId: String
    var routeId: String
    var shortName: String?
    var longName: String?
    var routeType: Int?
    var mode: String?
    var color: String?
    var textColor: String?
}

nonisolated struct TransitStopRef: Codable, Sendable, Equatable {
    var feedId: String
    var feedOnestopId: String?
    var stopId: String
    var mode: String?
}

nonisolated struct SearchResultMetadata: Codable, Sendable, Equatable {
    var place: Place?
    var brand: BrandSearchMeta?
    var transitLine: TransitLineRef?
    var transitStop: TransitStopRef?

    init(place: Place? = nil, brand: BrandSearchMeta? = nil) {
        self.place = place
        self.brand = brand
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        place = c.lenient(Place.self, .place)
        brand = c.lenient(BrandSearchMeta.self, .brand)
        transitLine = c.lenient(TransitLineRef.self, .transitLine)
        transitStop = c.lenient(TransitStopRef.self, .transitStop)
    }
}

/// A full search result (`SearchResult`): place types carry the place they open in `metadata.place`.
nonisolated struct SearchResult: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var type: SearchResultType
    var title: String
    var description: String?
    var icon: String?
    var iconPack: String?
    var iconCategory: String?
    var metadata = SearchResultMetadata()

    init(id: String, type: SearchResultType, title: String, description: String? = nil, icon: String? = nil,
         iconPack: String? = nil, iconCategory: String? = nil, metadata: SearchResultMetadata = SearchResultMetadata()) {
        self.id = id
        self.type = type
        self.title = title
        self.description = description
        self.icon = icon
        self.iconPack = iconPack
        self.iconCategory = iconCategory
        self.metadata = metadata
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        type = try c.decode(SearchResultType.self, forKey: .type)
        title = c.lenient(String.self, .title) ?? ""
        description = c.lenient(String.self, .description)
        icon = c.lenient(String.self, .icon)
        iconPack = c.lenient(String.self, .iconPack)
        iconCategory = c.lenient(String.self, .iconCategory)
        metadata = c.lenient(SearchResultMetadata.self, .metadata) ?? SearchResultMetadata()
    }

    /// `isPlaceSearchResult`: a place type that carries its place.
    var place: Place? { type.opensPlace ? metadata.place : nil }
}

/// A lightweight suggestion (`AutocompleteResult`).
nonisolated struct AutocompleteResult: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var type: SearchResultType
    var title: String
    var description: String?
    var icon: String?
    var iconPack: String?
    var iconCategory: String?
    var lat: Double?
    var lng: Double?
    var brand: BrandSearchMeta?
    var transitLine: TransitLineRef?
    var transitStop: TransitStopRef?
    /// The preset of a place big enough to hold arrival points (an airport, a campus).
    var arrivalPresetId: String?

    init(id: String, type: SearchResultType, title: String, description: String? = nil, icon: String? = nil,
         iconPack: String? = nil, iconCategory: String? = nil, lat: Double? = nil, lng: Double? = nil,
         brand: BrandSearchMeta? = nil) {
        self.id = id
        self.type = type
        self.title = title
        self.description = description
        self.icon = icon
        self.iconPack = iconPack
        self.iconCategory = iconCategory
        self.lat = lat
        self.lng = lng
        self.brand = brand
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        type = try c.decode(SearchResultType.self, forKey: .type)
        title = c.lenient(String.self, .title) ?? ""
        description = c.lenient(String.self, .description)
        icon = c.lenient(String.self, .icon)
        iconPack = c.lenient(String.self, .iconPack)
        iconCategory = c.lenient(String.self, .iconCategory)
        lat = c.lenient(Double.self, .lat)
        lng = c.lenient(Double.self, .lng)
        brand = c.lenient(BrandSearchMeta.self, .brand)
        transitLine = c.lenient(TransitLineRef.self, .transitLine)
        transitStop = c.lenient(TransitStopRef.self, .transitStop)
        arrivalPresetId = c.lenient(String.self, .arrivalPresetId)
    }
}

/// What a typed query is after (`QueryIntent`).
nonisolated struct QueryIntent: Codable, Sendable, Equatable {
    enum Kind: String, Codable, Sendable {
        case lookup, browse, ask
    }

    struct Named: Codable, Sendable, Equatable {
        var id: String
        var name: String
    }

    var intent: Kind
    var category: Named?
    var attributes: [Named]?
    var tags: [String: String]?
    var openNow: Bool?
    /// "HH:mm" on the place's own clock.
    var openUntil: String?
    var openAt: String?
    var residual: String = ""

    init(intent: Kind, category: Named? = nil, attributes: [Named]? = nil, tags: [String: String]? = nil,
         openNow: Bool? = nil, openUntil: String? = nil, openAt: String? = nil, residual: String = "") {
        self.intent = intent
        self.category = category
        self.attributes = attributes
        self.tags = tags
        self.openNow = openNow
        self.openUntil = openUntil
        self.openAt = openAt
        self.residual = residual
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        intent = c.lenient(Kind.self, .intent) ?? .lookup
        category = c.lenient(Named.self, .category)
        attributes = c.lenient([Named].self, .attributes)
        tags = c.lenient([String: String].self, .tags)
        openNow = c.lenient(Bool.self, .openNow)
        openUntil = c.lenient(String.self, .openUntil)
        openAt = c.lenient(String.self, .openAt)
        residual = c.lenient(String.self, .residual) ?? ""
    }
}

/// Decodes an array, dropping the elements that fail (an unknown result type, say).
nonisolated struct LenientList<Element: Decodable & Sendable>: Decodable, Sendable {
    var items: [Element]

    init(from decoder: Decoder) throws {
        var container = try decoder.unkeyedContainer()
        var items: [Element] = []
        while !container.isAtEnd {
            if let item = try? container.decode(Element.self) { items.append(item) } else { _ = try? container.decode(JSONValue.self) }
        }
        self.items = items
    }
}

nonisolated struct AutocompleteResponse: Decodable, Sendable {
    var results: [AutocompleteResult]
    var intent: QueryIntent?

    init(results: [AutocompleteResult], intent: QueryIntent? = nil) {
        self.results = results
        self.intent = intent
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        results = c.lenient(LenientList<AutocompleteResult>.self, .results)?.items ?? []
        intent = c.lenient(QueryIntent.self, .intent)
    }

    enum CodingKeys: String, CodingKey { case results, intent }
}

nonisolated struct SearchResponse: Decodable, Sendable {
    var results: [SearchResult]
    /// The id of the one result the query clearly means.
    var match: String?
    var intent: QueryIntent?

    init(results: [SearchResult], match: String? = nil, intent: QueryIntent? = nil) {
        self.results = results
        self.match = match
        self.intent = intent
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        results = c.lenient(LenientList<SearchResult>.self, .results)?.items ?? []
        match = c.lenient(String.self, .match)
        intent = c.lenient(QueryIntent.self, .intent)
    }

    enum CodingKeys: String, CodingKey { case results, match, intent }
}

/// A preset field a category search returns (`CategoryFieldDefinition`).
nonisolated struct CategoryFieldDefinition: Decodable, Sendable, Equatable {
    /// An option's label: a plain string or `{ title }`.
    struct Option: Sendable, Equatable {
        var value: String
        var title: String?
    }

    var id: String
    var key: String
    var type: String
    var label: String
    /// In the server's order.
    var options: [Option]?

    init(id: String, key: String, type: String, label: String, options: [Option]? = nil) {
        self.id = id
        self.key = key
        self.type = type
        self.label = label
        self.options = options
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = c.lenient(String.self, .id) ?? ""
        key = c.lenient(String.self, .key) ?? ""
        type = c.lenient(String.self, .type) ?? ""
        label = c.lenient(String.self, .label) ?? ""
        options = c.lenient(OrderedOptions.self, .options)?.options
    }

    enum CodingKeys: String, CodingKey { case id, key, type, label, options }
}

/// A JSON object's options in document order, which `[String: …]` would lose.
private nonisolated struct OrderedOptions: Decodable, Sendable {
    var options: [CategoryFieldDefinition.Option]

    private struct Key: CodingKey {
        var stringValue: String
        var intValue: Int? { nil }
        init(stringValue: String) { self.stringValue = stringValue }
        init?(intValue: Int) { nil }
    }

    private struct Titled: Decodable { var title: String? }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: Key.self)
        // Foundation's keyed container keeps the document's order in `allKeys`.
        options = c.allKeys.map { key in
            let title = (try? c.decode(String.self, forKey: key)) ?? (try? c.decode(Titled.self, forKey: key))?.title
            return CategoryFieldDefinition.Option(value: key.stringValue, title: title)
        }
    }
}

nonisolated struct CategorySearchResponse: Decodable, Sendable {
    var results: [Place]
    var fieldDefinitions: [CategoryFieldDefinition]
    var hasMore: Bool

    init(results: [Place], fieldDefinitions: [CategoryFieldDefinition] = [], hasMore: Bool = false) {
        self.results = results
        self.fieldDefinitions = fieldDefinitions
        self.hasMore = hasMore
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        results = c.lenient(LenientList<Place>.self, .results)?.items ?? []
        fieldDefinitions = c.lenient(LenientList<CategoryFieldDefinition>.self, .fieldDefinitions)?.items ?? []
        hasMore = c.lenient(Bool.self, .hasMore) ?? false
    }

    enum CodingKeys: String, CodingKey { case results, fieldDefinitions, hasMore }
}

/// The brand results' header (`BrandHeader`).
nonisolated struct BrandHeader: Decodable, Sendable, Equatable {
    var brandKey: String?
    var name: String?
    var locationCount: Double?
    var logoUrl: String?
}

nonisolated struct BrandSearchResponse: Decodable, Sendable {
    var brand: BrandHeader?
    var results: [Place]

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        brand = c.lenient(BrandHeader.self, .brand)
        results = c.lenient(LenientList<Place>.self, .results)?.items ?? []
    }

    enum CodingKeys: String, CodingKey { case brand, results }
}

/// A category from `GET /search/categories` (`CategoryResult`), the fields the app reads.
nonisolated struct CategoryResult: Codable, Sendable, Equatable {
    var id: String
    var name: String
    var iconName: String?
    var iconPack: String?
    var iconCategory: String?
}

/// A map box (`MapBounds`), as the search endpoints take it.
nonisolated struct MapBounds: Codable, Sendable, Equatable {
    var north: Double
    var south: Double
    var east: Double
    var west: Double
}
