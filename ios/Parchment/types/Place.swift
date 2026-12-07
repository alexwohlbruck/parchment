import Foundation

// Mirrors `server/src/types/place.types.ts`. Every field decodes leniently: one malformed field drops
// that field, not the place.

nonisolated struct AttributedValue<Value: Codable & Sendable & Equatable>: Codable, Sendable, Equatable {
    var value: Value
    var sourceId: String
    var timestamp: String?
    var updatedBy: String?

    init(value: Value, sourceId: String, timestamp: String? = nil, updatedBy: String? = nil) {
        self.value = value
        self.sourceId = sourceId
        self.timestamp = timestamp
        self.updatedBy = updatedBy
    }
}

nonisolated struct Coordinates: Codable, Sendable, Equatable {
    var lat: Double
    var lng: Double
}

nonisolated struct PlaceGeometry: Codable, Sendable, Equatable {
    enum Kind: String, Codable, Sendable {
        case point, linestring, polygon, multipolygon
    }

    struct Bounds: Codable, Sendable, Equatable {
        var minLat: Double
        var minLng: Double
        var maxLat: Double
        var maxLng: Double
    }

    var type: Kind
    var center: Coordinates
    var plusCode: String?
    var bounds: Bounds?
    var nodes: [Coordinates]?
    var rings: [[Coordinates]]?
    /// Each polygon's rings, exterior first. Older servers sent one flat ring per polygon.
    var polygons: [[[Coordinates]]]?

    init(type: Kind, center: Coordinates, bounds: Bounds? = nil, nodes: [Coordinates]? = nil,
         rings: [[Coordinates]]? = nil, polygons: [[[Coordinates]]]? = nil) {
        self.type = type
        self.center = center
        self.bounds = bounds
        self.nodes = nodes
        self.rings = rings
        self.polygons = polygons
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        type = try c.decode(Kind.self, forKey: .type)
        center = try c.decode(Coordinates.self, forKey: .center)
        plusCode = c.lenient(String.self, .plusCode)
        bounds = c.lenient(Bounds.self, .bounds)
        nodes = c.lenient([Coordinates].self, .nodes)
        rings = c.lenient([[Coordinates]].self, .rings)
        polygons = c.lenient([[[Coordinates]]].self, .polygons)
            ?? c.lenient([[Coordinates]].self, .polygons)?.map { [$0] }
    }
}

nonisolated struct PlacePhoto: Codable, Sendable, Equatable {
    var url: String
    var sourceId: String
    var width: Double?
    var height: Double?
    var alt: String?
    var isPrimary: Bool?
    var isCover: Bool?
    var isLogo: Bool?
    var metadata: [String: String]?
}

nonisolated struct Address: Codable, Sendable, Equatable {
    var street1: String?
    var street2: String?
    var neighborhood: String?
    var locality: String?
    var region: String?
    var postalCode: String?
    var country: String?
    var countryCode: String?
    var formatted: String?
}

nonisolated struct OpeningTime: Codable, Sendable, Equatable {
    /// 0–6 from Sunday.
    var day: Int
    /// "HH:mm"
    var open: String
    var close: String
}

nonisolated struct OpeningHours: Codable, Sendable, Equatable {
    var regularHours: [OpeningTime]
    var isOpen24_7: Bool
    var isPermanentlyClosed: Bool
    var isTemporarilyClosed: Bool
    var holidayHours: [String: [OpeningTime]]?
    var rawText: String?
    var nextOpenDate: String?

    init(regularHours: [OpeningTime], isOpen24_7: Bool = false, isPermanentlyClosed: Bool = false,
         isTemporarilyClosed: Bool = false, rawText: String? = nil, nextOpenDate: String? = nil) {
        self.regularHours = regularHours
        self.isOpen24_7 = isOpen24_7
        self.isPermanentlyClosed = isPermanentlyClosed
        self.isTemporarilyClosed = isTemporarilyClosed
        self.rawText = rawText
        self.nextOpenDate = nextOpenDate
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        regularHours = c.lenient([OpeningTime].self, .regularHours) ?? []
        isOpen24_7 = c.lenient(Bool.self, .isOpen24_7) ?? false
        isPermanentlyClosed = c.lenient(Bool.self, .isPermanentlyClosed) ?? false
        isTemporarilyClosed = c.lenient(Bool.self, .isTemporarilyClosed) ?? false
        holidayHours = c.lenient([String: [OpeningTime]].self, .holidayHours)
        rawText = c.lenient(String.self, .rawText)
        nextOpenDate = c.lenient(String.self, .nextOpenDate)
    }
}

/// An amenity value: a string, a boolean or a number.
nonisolated enum AmenityValue: Codable, Sendable, Equatable {
    case string(String), bool(Bool), number(Double)

    init(from decoder: Decoder) throws {
        let c = try decoder.singleValueContainer()
        if let value = try? c.decode(Bool.self) { self = .bool(value) }
        else if let value = try? c.decode(Double.self) { self = .number(value) }
        else { self = .string(try c.decode(String.self)) }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        switch self {
        case .string(let value): try c.encode(value)
        case .bool(let value): try c.encode(value)
        case .number(let value): try c.encode(value)
        }
    }

    var string: String? {
        if case .string(let value) = self { value } else { nil }
    }
}

nonisolated struct ContactInfo: Codable, Sendable, Equatable {
    var phone: AttributedValue<String>?
    var email: AttributedValue<String>?
    var website: AttributedValue<String>?
    var websites: AttributedValue<[String]>?
    var socials: [String: AttributedValue<String>]?

    init(phone: AttributedValue<String>? = nil, email: AttributedValue<String>? = nil,
         website: AttributedValue<String>? = nil, websites: AttributedValue<[String]>? = nil) {
        self.phone = phone
        self.email = email
        self.website = website
        self.websites = websites
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        phone = c.lenient(AttributedValue<String>.self, .phone)
        email = c.lenient(AttributedValue<String>.self, .email)
        website = c.lenient(AttributedValue<String>.self, .website)
        websites = c.lenient(AttributedValue<[String]>.self, .websites)
        socials = c.lenient([String: AttributedValue<String>].self, .socials)
    }
}

nonisolated struct PlaceRatings: Codable, Sendable, Equatable {
    var rating: AttributedValue<Double>
    var reviewCount: AttributedValue<Double>?
}

nonisolated struct PlaceIcon: Codable, Sendable, Equatable {
    var category: String
    var icon: String
    var iconPack: String
    var presetId: String?
}

nonisolated struct DisplayChip: Codable, Sendable, Equatable {
    var key: String
    var value: String
    var label: String
    var icon: String
    var sentiment: String?
    var section: String?
    var category: String?
    var searchId: String?
}

nonisolated struct SourceReference: Codable, Sendable, Equatable {
    var id: String?
    var name: String?
    var url: String?
    var updated: String?
    var updatedBy: String?
}

nonisolated struct Place: Codable, Sendable, Equatable {
    var id: String
    var externalIds: [String: String] = [:]
    var name: AttributedValue<String>?
    var description: AttributedValue<String>?
    var placeType: AttributedValue<String>?
    var geometry: AttributedValue<PlaceGeometry>?
    var photos: [AttributedValue<PlacePhoto>] = []
    var address: AttributedValue<Address>?
    var contactInfo: ContactInfo?
    var openingHours: AttributedValue<OpeningHours>?
    var amenities: [String: AttributedValue<AmenityValue>] = [:]
    var ratings: PlaceRatings?
    var displayChips: [DisplayChip] = []
    var icon: PlaceIcon?
    var timezone: String?
    var sources: [SourceReference] = []
    var reviews: [AttributedValue<Review>] = []
    var tags: [String: String]?
    var summary: String?
    var widgets: [WidgetDescriptor] = []
    var nearbyCategories: [NearbyCategory] = []
    var brand: PlaceBrand?
    /// Set on a GTFS-only stop, which opens by name and point.
    var transitStop: TransitStopRef?
    /// Set on a transit line result, which wears its bullet.
    var transitLine: TransitLineRef?

    // Read by later phases (10c, Library, Transit, Ask); kept so the decoder's shape doesn't change.
    var placeActions: JSONValue?
    var transit: JSONValue?
    var relations: JSONValue?
    var unmapped: JSONValue?
    var bookmark: JSONValue?
    var collectionIds: [String]?
    var popularity: JSONValue?
    var popularHours: JSONValue?
    var lastUpdated: String?
    var createdAt: String?

    init(id: String) {
        self.id = id
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        externalIds = c.lenient([String: String].self, .externalIds) ?? [:]
        name = c.lenient(AttributedValue<String>.self, .name)
        description = c.lenient(AttributedValue<String>.self, .description)
        placeType = c.lenient(AttributedValue<String>.self, .placeType)
        geometry = c.lenient(AttributedValue<PlaceGeometry>.self, .geometry)
        photos = c.lenientArray(AttributedValue<PlacePhoto>.self, .photos)
        address = c.lenient(AttributedValue<Address>.self, .address)
        contactInfo = c.lenient(ContactInfo.self, .contactInfo)
        openingHours = c.lenient(AttributedValue<OpeningHours>.self, .openingHours)
        amenities = (c.lenient([String: LenientElement<AttributedValue<AmenityValue>>].self, .amenities) ?? [:])
            .compactMapValues(\.value)
        ratings = c.lenient(PlaceRatings.self, .ratings)
        displayChips = c.lenientArray(DisplayChip.self, .displayChips)
        icon = c.lenient(PlaceIcon.self, .icon)
        timezone = c.lenient(String.self, .timezone)
        sources = c.lenientArray(SourceReference.self, .sources)
        reviews = c.lenientArray(AttributedValue<Review>.self, .reviews)
        placeActions = c.lenient(JSONValue.self, .placeActions)
        transit = c.lenient(JSONValue.self, .transit)
        relations = c.lenient(JSONValue.self, .relations)
        tags = c.lenient([String: String].self, .tags)
        summary = c.lenient(String.self, .summary)
        widgets = c.lenientArray(WidgetDescriptor.self, .widgets)
        nearbyCategories = c.lenientArray(NearbyCategory.self, .nearbyCategories)
        brand = c.lenient(PlaceBrand.self, .brand)
        transitStop = c.lenient(TransitStopRef.self, .transitStop)
        transitLine = c.lenient(TransitLineRef.self, .transitLine)
        unmapped = c.lenient(JSONValue.self, .unmapped)
        bookmark = c.lenient(JSONValue.self, .bookmark)
        collectionIds = c.lenient([String].self, .collectionIds)
        popularity = c.lenient(JSONValue.self, .popularity)
        popularHours = c.lenient(JSONValue.self, .popularHours)
        lastUpdated = c.lenient(String.self, .lastUpdated)
        createdAt = c.lenient(String.self, .createdAt)
    }
}

/// Decodes to nil instead of failing, so one bad element doesn't sink its collection.
private nonisolated struct LenientElement<Wrapped: Decodable>: Decodable {
    let value: Wrapped?

    init(from decoder: Decoder) throws {
        value = try? Wrapped(from: decoder)
    }
}

extension KeyedDecodingContainer {
    nonisolated func lenient<T: Decodable>(_ type: T.Type, _ key: Key) -> T? {
        (try? decodeIfPresent(type, forKey: key)) ?? nil
    }

    nonisolated func lenientArray<T: Decodable>(_ type: T.Type, _ key: Key) -> [T] {
        lenient([LenientElement<T>].self, key)?.compactMap(\.value) ?? []
    }
}
