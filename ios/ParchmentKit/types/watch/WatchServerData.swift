import Foundation

/// What the watch fetches for itself with its own session (31j): the account, synced settings and the Library's
/// plaintext rows. Encrypted collections, friends and synced recents still come only from the phone.
public nonisolated struct WatchServerData: Codable, Equatable, Sendable {
    public var handle: String?
    public var units: UnitSystem?
    public var language: String?
    public var haptics: Bool?
    public var leaveBy: Bool?
    public var frequents: [WatchContext.Place]
    public var favourites: [WatchContext.Place]
    public var savedStops: [WatchContext.Stop]
    /// Nil in data stored before 31o.
    public var collections: [WatchCollection]?
    /// The identity's key version, which 31m's keys must match.
    public var kmVersion: Int?
    public var fetchedAt: Date

    public init(handle: String? = nil, units: UnitSystem? = nil, language: String? = nil, haptics: Bool? = nil, leaveBy: Bool? = nil,
                frequents: [WatchContext.Place] = [], favourites: [WatchContext.Place] = [], savedStops: [WatchContext.Stop] = [],
                collections: [WatchCollection]? = nil, kmVersion: Int? = nil, fetchedAt: Date) {
        self.handle = handle
        self.units = units
        self.language = language
        self.haptics = haptics
        self.leaveBy = leaveBy
        self.frequents = frequents
        self.favourites = favourites
        self.savedStops = savedStops
        self.collections = collections
        self.kmVersion = kmVersion
        self.fetchedAt = fetchedAt
    }
}

/// A row of `GET /library/bookmarks` or `/library/bookmarks/frequents`, as far as the watch reads it.
public nonisolated struct WatchBookmark: Decodable, Equatable, Sendable {
    public var id: String
    public var name: String
    public var address: String?
    public var lat: Double?
    public var lng: Double?
    public var icon: String?
    public var frequentType: String?
    public var externalIds: [String: String]?
    public var collectionIds: [String]?

    public init(id: String, name: String, address: String? = nil, lat: Double?, lng: Double?, icon: String? = nil, frequentType: String? = nil,
                externalIds: [String: String]? = nil, collectionIds: [String]? = nil) {
        self.id = id
        self.name = name
        self.address = address
        self.lat = lat
        self.lng = lng
        self.icon = icon
        self.frequentType = frequentType
        self.externalIds = externalIds
        self.collectionIds = collectionIds
    }
}

/// `GET /users/me/preferences`, as far as the watch reads it.
public nonisolated struct WatchPreferences: Decodable, Equatable, Sendable {
    public struct Navigation: Decodable, Equatable, Sendable {
        public struct Guidance: Decodable, Equatable, Sendable {
            public var watchHaptics: Bool?
            public var watchLeaveBy: Bool?
        }

        public var guidance: Guidance?
    }

    public var language: String?
    public var unitSystem: UnitSystem?
    public var navigation: Navigation?
}
