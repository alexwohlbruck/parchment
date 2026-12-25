import Foundation

// The parts of `server/src/types/place.types.ts` the phone and the watch both read. Every field decodes leniently.

public nonisolated struct AttributedValue<Value: Codable & Sendable & Equatable>: Codable, Sendable, Equatable {
    public var value: Value
    public var sourceId: String
    public var timestamp: String?
    public var updatedBy: String?

    public init(value: Value, sourceId: String, timestamp: String? = nil, updatedBy: String? = nil) {
        self.value = value
        self.sourceId = sourceId
        self.timestamp = timestamp
        self.updatedBy = updatedBy
    }
}

public nonisolated struct Address: Codable, Sendable, Equatable {
    public var street1: String?
    public var street2: String?
    public var neighborhood: String?
    public var locality: String?
    public var region: String?
    public var postalCode: String?
    public var country: String?
    public var countryCode: String?
    public var formatted: String?

    public init(street1: String? = nil, street2: String? = nil, neighborhood: String? = nil, locality: String? = nil, region: String? = nil,
                postalCode: String? = nil, country: String? = nil, countryCode: String? = nil, formatted: String? = nil) {
        self.street1 = street1
        self.street2 = street2
        self.neighborhood = neighborhood
        self.locality = locality
        self.region = region
        self.postalCode = postalCode
        self.country = country
        self.countryCode = countryCode
        self.formatted = formatted
    }
}

public nonisolated struct OpeningTime: Codable, Sendable, Equatable {
    /// 0–6 from Sunday.
    public var day: Int
    /// "HH:mm"
    public var open: String
    public var close: String

    public init(day: Int, open: String, close: String) {
        self.day = day
        self.open = open
        self.close = close
    }
}

public nonisolated struct OpeningHours: Codable, Sendable, Equatable {
    public var regularHours: [OpeningTime]
    public var isOpen24_7: Bool
    public var isPermanentlyClosed: Bool
    public var isTemporarilyClosed: Bool
    public var holidayHours: [String: [OpeningTime]]?
    public var rawText: String?
    public var nextOpenDate: String?

    public init(regularHours: [OpeningTime], isOpen24_7: Bool = false, isPermanentlyClosed: Bool = false,
                isTemporarilyClosed: Bool = false, rawText: String? = nil, nextOpenDate: String? = nil) {
        self.regularHours = regularHours
        self.isOpen24_7 = isOpen24_7
        self.isPermanentlyClosed = isPermanentlyClosed
        self.isTemporarilyClosed = isTemporarilyClosed
        self.rawText = rawText
        self.nextOpenDate = nextOpenDate
    }

    public init(from decoder: Decoder) throws {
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

public nonisolated struct PlaceRatings: Codable, Sendable, Equatable {
    public var rating: AttributedValue<Double>
    public var reviewCount: AttributedValue<Double>?

    public init(rating: AttributedValue<Double>, reviewCount: AttributedValue<Double>? = nil) {
        self.rating = rating
        self.reviewCount = reviewCount
    }
}
