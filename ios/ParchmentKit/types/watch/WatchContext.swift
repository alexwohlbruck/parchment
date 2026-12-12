import Foundation

/// What the phone tells its watch (31a): the account, places and settings, decrypted on the phone. Plaintext only; no
/// key material ever goes in here.
public nonisolated struct WatchContext: Codable, Equatable, Sendable {
    public static let version = 1

    public struct Account: Codable, Equatable, Sendable {
        public var handle: String
        public var displayName: String?
        public var server: URL

        public init(handle: String, displayName: String? = nil, server: URL) {
            self.handle = handle
            self.displayName = displayName
            self.server = server
        }
    }

    public struct Settings: Codable, Equatable, Sendable {
        public var units: UnitSystem
        public var language: String
        /// The travel mode Directions last used, for a destination with no trip memory.
        public var mode: String?
        public var haptics: Bool
        /// *Remind me when to leave*: a notification on the watch 5 minutes before Leave by's plan.
        public var leaveBy: Bool

        public init(units: UnitSystem, language: String, mode: String? = nil, haptics: Bool = true, leaveBy: Bool = false) {
            self.units = units
            self.language = language
            self.mode = mode
            self.haptics = haptics
            self.leaveBy = leaveBy
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            units = try c.decode(UnitSystem.self, forKey: .units)
            language = try c.decode(String.self, forKey: .language)
            mode = try c.decodeIfPresent(String.self, forKey: .mode)
            haptics = try c.decodeIfPresent(Bool.self, forKey: .haptics) ?? true
            leaveBy = try c.decodeIfPresent(Bool.self, forKey: .leaveBy) ?? false
        }
    }

    public struct Place: Codable, Equatable, Sendable, Identifiable {
        public enum Kind: String, Codable, Sendable { case home, work, school, custom, saved }

        public var id: String
        public var kind: Kind
        public var name: String
        public var subtitle: String?
        public var coordinates: Coordinates
        public var path: String

        public init(id: String, kind: Kind, name: String, subtitle: String? = nil, coordinates: Coordinates, path: String) {
            self.id = id
            self.kind = kind
            self.name = name
            self.subtitle = subtitle
            self.coordinates = coordinates
            self.path = path
        }
    }

    public struct Stop: Codable, Hashable, Sendable, Identifiable {
        public var id: String
        public var name: String
        public var coordinates: Coordinates

        public init(id: String, name: String, coordinates: Coordinates) {
            self.id = id
            self.name = name
            self.coordinates = coordinates
        }
    }

    public struct Recent: Codable, Equatable, Sendable {
        public enum Kind: String, Codable, Sendable { case place, search }

        public var kind: Kind
        public var title: String
        public var subtitle: String?
        public var coordinates: Coordinates?
        public var query: String?

        public init(kind: Kind, title: String, subtitle: String? = nil, coordinates: Coordinates? = nil, query: String? = nil) {
            self.kind = kind
            self.title = title
            self.subtitle = subtitle
            self.coordinates = coordinates
            self.query = query
        }
    }

    public struct Friend: Codable, Hashable, Sendable {
        public var handle: String
        public var name: String
        public var coordinates: Coordinates
        public var accuracy: Double?
        public var updatedAt: Date
        public var place: String?
        public var battery: Double?
        /// The picture's image key, sent separately as a file (`WatchImage`).
        public var avatar: String?

        public init(handle: String, name: String, coordinates: Coordinates, accuracy: Double? = nil, updatedAt: Date, place: String? = nil,
                    battery: Double? = nil, avatar: String? = nil) {
            self.handle = handle
            self.name = name
            self.coordinates = coordinates
            self.accuracy = accuracy
            self.updatedAt = updatedAt
            self.place = place
            self.battery = battery
            self.avatar = avatar
        }
    }

    public var version: Int
    public var account: Account
    public var settings: Settings
    public var frequents: [Place]
    /// In 13c's Saved order.
    public var favourites: [Place]
    public var savedStops: [Stop]
    /// Newest first.
    public var recents: [Recent]
    public var friends: [Friend]
    /// The last mode guidance used to each destination (23i trip memory).
    public var tripMemory: TripMemory
    /// Saved trips still to leave, for Leave by (23i).
    public var upcomingTrips: [LeaveByDestination]
    /// Where the phone last was, for a watch that has no fix of its own.
    public var phoneLocation: Coordinates?
    /// The phone's offline areas to keep on the watch too (31l), while *Save on my watch too* is on.
    public var offlineAreas: [WatchOfflineArea]
    public var sentAt: Date

    /// The phone sends at most this many offline areas.
    public static let maxOfflineAreas = 20

    public init(version: Int = WatchContext.version, account: Account, settings: Settings, frequents: [Place] = [], favourites: [Place] = [],
                savedStops: [Stop] = [], recents: [Recent] = [], friends: [Friend] = [], tripMemory: TripMemory = TripMemory(),
                upcomingTrips: [LeaveByDestination] = [], phoneLocation: Coordinates? = nil, offlineAreas: [WatchOfflineArea] = [], sentAt: Date) {
        self.version = version
        self.account = account
        self.settings = settings
        self.frequents = frequents
        self.favourites = favourites
        self.savedStops = savedStops
        self.recents = recents
        self.friends = friends
        self.tripMemory = tripMemory
        self.upcomingTrips = upcomingTrips
        self.phoneLocation = phoneLocation
        self.offlineAreas = offlineAreas
        self.sentAt = sentAt
    }

    /// Lists added after version 1 shipped default to empty, so a context stored by an older build still reads.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.decode(Int.self, forKey: .version)
        account = try c.decode(Account.self, forKey: .account)
        settings = try c.decode(Settings.self, forKey: .settings)
        frequents = try c.decode([Place].self, forKey: .frequents)
        favourites = try c.decode([Place].self, forKey: .favourites)
        savedStops = try c.decode([Stop].self, forKey: .savedStops)
        recents = try c.decode([Recent].self, forKey: .recents)
        friends = try c.decode([Friend].self, forKey: .friends)
        tripMemory = try c.decode(TripMemory.self, forKey: .tripMemory)
        upcomingTrips = try c.decodeIfPresent([LeaveByDestination].self, forKey: .upcomingTrips) ?? []
        phoneLocation = try c.decodeIfPresent(Coordinates.self, forKey: .phoneLocation)
        offlineAreas = try c.decodeIfPresent([WatchOfflineArea].self, forKey: .offlineAreas) ?? []
        sentAt = try c.decode(Date.self, forKey: .sentAt)
    }

    /// Where Leave by may send the user next: the frequents and the saved trips.
    public var leaveByDestinations: (frequents: [LeaveByDestination], trips: [LeaveByDestination]) {
        let frequents = self.frequents.map { place in
            LeaveByDestination(id: place.id, kind: LeaveByDestination.Kind(rawValue: place.kind.rawValue) ?? .custom, name: place.name,
                               coordinates: place.coordinates, path: place.path)
        }
        return (frequents, upcomingTrips)
    }

    /// The mode to open a destination's route in: the one last taken there, else Directions' last, else walking.
    public func mode(to destination: Coordinates) -> String {
        WatchModes.normalized(tripMemory.mode(to: destination) ?? settings.mode)
    }
}

/// The modes the watch plans in, in the picker's order.
public nonisolated enum WatchModes {
    public static let all = ["walking", "biking", "transit", "driving"]

    /// The phone's names, folded onto the picker's; anything else falls back to walking.
    public static func normalized(_ mode: String?) -> String {
        switch mode {
        case "cycling": "biking"
        case let mode? where all.contains(mode): mode
        default: "walking"
        }
    }

    public static func symbol(_ mode: String) -> String {
        switch mode {
        case "biking": "bicycle"
        case "transit": "tram.fill"
        case "driving": "car.fill"
        default: "figure.walk"
        }
    }
}
