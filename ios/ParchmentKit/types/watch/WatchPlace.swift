import Foundation

/// A place a watch page opens (31o): what the row that opened it knew, enough to look up its details.
public nonisolated struct WatchPlaceRef: Codable, Hashable, Sendable {
    public var id: String
    public var name: String
    public var coordinates: Coordinates
    /// The app path, `/place/osm/node/1`, when the row had one.
    public var path: String?
    /// A frequent's type (`home`, `work`), which has no details of its own beyond its point.
    public var frequent: String?
    public var subtitle: String?

    public init(id: String, name: String, coordinates: Coordinates, path: String? = nil, frequent: String? = nil, subtitle: String? = nil) {
        self.id = id
        self.name = name
        self.coordinates = coordinates
        self.path = path
        self.frequent = frequent
        self.subtitle = subtitle
    }

    public init(_ place: WatchContext.Place) {
        let frequent: String? = switch place.kind {
        case .saved: nil
        default: place.kind.rawValue
        }
        self.init(id: place.id, name: place.name, coordinates: place.coordinates, path: place.path, frequent: frequent, subtitle: place.subtitle)
    }

    public init(_ result: WatchSearchResult) {
        self.init(id: result.id, name: result.title, coordinates: result.coordinates, subtitle: result.detail)
    }

    public var destination: WatchDestination { WatchDestination(name: name, coordinates: coordinates) }
}

/// `GET /places/details?fields=watch`: the slice of a place its watch page reads.
public nonisolated struct WatchPlaceDetails: Decodable, Equatable, Sendable {
    public struct Icon: Decodable, Equatable, Sendable {
        public var icon: String
        public var iconPack: String
    }

    public struct Geometry: Codable, Equatable, Sendable {
        public var center: Coordinates
    }

    public struct Contact: Decodable, Equatable, Sendable {
        public var phone: AttributedValue<String>?
    }

    public var id: String
    public var externalIds: [String: String]
    public var name: String?
    public var placeType: String?
    public var center: Coordinates?
    public var address: Address?
    public var phone: String?
    public var openingHours: OpeningHours?
    public var ratings: PlaceRatings?
    public var timezone: String?
    public var icon: Icon?

    public init(id: String, externalIds: [String: String] = [:], name: String? = nil, placeType: String? = nil, center: Coordinates? = nil,
                address: Address? = nil, phone: String? = nil, openingHours: OpeningHours? = nil, ratings: PlaceRatings? = nil,
                timezone: String? = nil, icon: Icon? = nil) {
        self.id = id
        self.externalIds = externalIds
        self.name = name
        self.placeType = placeType
        self.center = center
        self.address = address
        self.phone = phone
        self.openingHours = openingHours
        self.ratings = ratings
        self.timezone = timezone
        self.icon = icon
    }

    private enum CodingKeys: String, CodingKey {
        case id, externalIds, name, placeType, geometry, address, contactInfo, openingHours, ratings, timezone, icon
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        externalIds = c.lenient([String: String].self, .externalIds) ?? [:]
        name = c.lenient(AttributedValue<String>.self, .name)?.value.nilIfEmpty
        placeType = c.lenient(AttributedValue<String>.self, .placeType)?.value.nilIfEmpty
        center = c.lenient(AttributedValue<Geometry>.self, .geometry)?.value.center
        address = c.lenient(AttributedValue<Address>.self, .address)?.value
        phone = c.lenient(Contact.self, .contactInfo)?.phone?.value.nilIfEmpty
        openingHours = c.lenient(AttributedValue<OpeningHours>.self, .openingHours)?.value
        ratings = c.lenient(PlaceRatings.self, .ratings)
        timezone = c.lenient(String.self, .timezone)
        icon = c.lenient(Icon.self, .icon)
    }
}

/// A collection as the watch lists it (31o): the user's own, then friends' shared ones, plaintext only.
public nonisolated struct WatchCollection: Codable, Equatable, Sendable, Identifiable {
    public var id: String
    public var name: String
    public var places: [WatchContext.Place]
    /// The friend who shared it; nil for the user's own.
    public var sharedBy: String?
    /// Places can be saved to it from the watch.
    public var writable: Bool

    public init(id: String, name: String, places: [WatchContext.Place], sharedBy: String? = nil, writable: Bool = true) {
        self.id = id
        self.name = name
        self.places = places
        self.sharedBy = sharedBy
        self.writable = writable
    }
}

/// A row of `GET /library/collections`, `…/shared-with-me` or `…/:id`, as far as the watch reads it.
public nonisolated struct WatchCollectionRow: Decodable, Equatable, Sendable {
    public var id: String
    public var name: String?
    public var scheme: String?
    public var archivedAt: String?
    public var role: String?
    public var senderHandle: String?
    public var bookmarks: [WatchBookmark]?
    /// The owner's id, which a private collection's envelopes are bound to.
    public var userId: String?
    public var metadataEncrypted: String?
    public var metadataKeyVersion: Int?

    public init(id: String, name: String?, scheme: String? = "server-key", archivedAt: String? = nil, role: String? = nil,
                senderHandle: String? = nil, bookmarks: [WatchBookmark]? = nil, userId: String? = nil, metadataEncrypted: String? = nil,
                metadataKeyVersion: Int? = nil) {
        self.id = id
        self.name = name
        self.scheme = scheme
        self.archivedAt = archivedAt
        self.role = role
        self.senderHandle = senderHandle
        self.bookmarks = bookmarks
        self.userId = userId
        self.metadataEncrypted = metadataEncrypted
        self.metadataKeyVersion = metadataKeyVersion
    }

    /// Sealed end to end: the watch opens it only with 31m's keys.
    public var isPrivate: Bool { scheme == "user-e2ee" }
}
