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

        public init(units: UnitSystem, language: String, mode: String? = nil, haptics: Bool = true) {
            self.units = units
            self.language = language
            self.mode = mode
            self.haptics = haptics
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

    public struct Stop: Codable, Equatable, Sendable, Identifiable {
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

    public struct Friend: Codable, Equatable, Sendable {
        public var handle: String
        public var name: String
        public var coordinates: Coordinates
        public var accuracy: Double?
        public var updatedAt: Date
        public var place: String?
        public var battery: Double?

        public init(handle: String, name: String, coordinates: Coordinates, accuracy: Double? = nil, updatedAt: Date, place: String? = nil,
                    battery: Double? = nil) {
            self.handle = handle
            self.name = name
            self.coordinates = coordinates
            self.accuracy = accuracy
            self.updatedAt = updatedAt
            self.place = place
            self.battery = battery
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
    /// Where the phone last was, for a watch that has no fix of its own.
    public var phoneLocation: Coordinates?
    public var sentAt: Date

    public init(version: Int = WatchContext.version, account: Account, settings: Settings, frequents: [Place] = [], favourites: [Place] = [],
                savedStops: [Stop] = [], recents: [Recent] = [], friends: [Friend] = [], tripMemory: TripMemory = TripMemory(),
                phoneLocation: Coordinates? = nil, sentAt: Date) {
        self.version = version
        self.account = account
        self.settings = settings
        self.frequents = frequents
        self.favourites = favourites
        self.savedStops = savedStops
        self.recents = recents
        self.friends = friends
        self.tripMemory = tripMemory
        self.phoneLocation = phoneLocation
        self.sentAt = sentAt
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
