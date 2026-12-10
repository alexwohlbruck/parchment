import Foundation
import ParchmentKit

// Mirrors `server/src/types/place-widget.types.ts`, `place-transit.types.ts` (`BikeshareStatus`) and the review,
// brand and nearby-category types in `place.types.ts`.

nonisolated enum WidgetType: String, Sendable {
    case transit
    case relatedPlaces = "related_places"
    case osmTags = "osm_tags"
    case bikeshare
}

nonisolated struct WidgetDescriptor: Codable, Sendable, Equatable {
    enum DataType: String, Codable, Sendable {
        case `static`, async
    }

    /// Raw, so a type this build doesn't know is skipped rather than failing the place.
    var type: String
    var dataType: DataType
    var title: String
    var estimatedHeight: Double
    var params: [String: JSONValue]

    var widgetType: WidgetType? { WidgetType(rawValue: type) }

    /// The params as the query string sends them.
    var query: [String: String] {
        params.compactMapValues { value in
            switch value {
            case .string(let text): text
            case .number(let number): number == number.rounded() && abs(number) < 1e15 ? String(Int(number)) : String(number)
            case .bool(let flag): String(flag)
            case .null, .array, .object: nil
            }
        }
    }
}

nonisolated struct WidgetResponse<Value: Codable & Sendable & Equatable>: Codable, Sendable, Equatable {
    var type: String
    var data: AttributedValue<Value>
    var sources: [SourceReference]

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        type = try c.decode(String.self, forKey: .type)
        data = try c.decode(AttributedValue<Value>.self, forKey: .data)
        sources = c.lenientArray(SourceReference.self, .sources)
    }
}

nonisolated struct RelatedParent: Codable, Sendable, Equatable {
    var id: String
    var name: String?
    var placeType: String?
    var icon: PlaceIcon?
}

nonisolated struct RelatedPlacesData: Codable, Sendable, Equatable {
    enum Strategy: String, Codable, Sendable {
        case children, parent, admin
    }

    var strategy: Strategy
    var children: [Place]
    var parents: [RelatedParent]
    var hasMore: Bool
    var offset: Int?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        strategy = try c.decode(Strategy.self, forKey: .strategy)
        children = c.lenientArray(Place.self, .children)
        parents = c.lenientArray(RelatedParent.self, .parents)
        hasMore = c.lenient(Bool.self, .hasMore) ?? false
        offset = c.lenient(Int.self, .offset)
    }
}

nonisolated struct BikeshareStatus: Codable, Sendable, Equatable {
    var systemName: String?
    var `operator`: String?
    var bikesAvailable: Int
    var ebikesAvailable: Int
    var scootersAvailable: Int
    var docksAvailable: Int
    var isRenting: Bool
    var isReturning: Bool
    var lastReported: String?
}

nonisolated struct Review: Codable, Sendable, Equatable {
    var id: String
    var text: String
    /// 0–1, when the source rates each review.
    var rating: Double?
    var authorName: String?
    var createdAt: String?
    var helpfulCount: Double?
    var url: String?
}

nonisolated struct NearbyCategory: Codable, Sendable, Equatable {
    var presetId: String
    var name: String
    var icon: String?
    var iconPack: String?
    var iconCategory: String?
}

nonisolated struct PlaceBrand: Codable, Sendable, Equatable {
    var brandKey: String
    var name: String
    var wikidata: String?
    var logoUrl: String?
}
