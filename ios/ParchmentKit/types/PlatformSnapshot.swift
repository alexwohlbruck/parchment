import Foundation

/// What the widgets, intents, Spotlight and the share extension know of the signed-in account, written by the app to
/// the App Group. Only names and points: no notes, nothing an extension would need a key for.
public nonisolated struct PlatformSnapshot: Codable, Equatable, Sendable {
    /// Home, Work, School or a custom frequent, named in the app's language.
    public struct Frequent: Codable, Equatable, Sendable, Identifiable {
        public var id: String
        /// `home`, `work`, `school` or `custom`.
        public var type: String
        public var name: String
        public var coordinates: Coordinates
        /// The place's web path.
        public var path: String

        public init(id: String, type: String, name: String, coordinates: Coordinates, path: String) {
            self.id = id
            self.type = type
            self.name = name
            self.coordinates = coordinates
            self.path = path
        }
    }

    public struct Place: Codable, Equatable, Sendable, Identifiable {
        public var id: String
        public var name: String
        public var address: String?
        public var coordinates: Coordinates
        public var path: String
        public var collections: [String]

        public init(id: String, name: String, address: String? = nil, coordinates: Coordinates, path: String, collections: [String] = []) {
            self.id = id
            self.name = name
            self.address = address
            self.coordinates = coordinates
            self.path = path
            self.collections = collections
        }
    }

    /// A saved place the board widget can ask for departures, by its point and name as the stop page does.
    public struct Stop: Codable, Equatable, Sendable, Identifiable {
        public var id: String
        public var name: String
        public var coordinates: Coordinates
        public var path: String

        public init(id: String, name: String, coordinates: Coordinates, path: String) {
            self.id = id
            self.name = name
            self.coordinates = coordinates
            self.path = path
        }
    }

    public struct Collection: Codable, Equatable, Sendable, Identifiable {
        public var id: String
        public var name: String
        public var icon: String
        public var iconPack: String
        public var color: String
        public var isPrivate: Bool

        public init(id: String, name: String, icon: String, iconPack: String, color: String, isPrivate: Bool) {
            self.id = id
            self.name = name
            self.icon = icon
            self.iconPack = iconPack
            self.color = color
            self.isPrivate = isPrivate
        }
    }

    public var server: URL
    public var userId: String
    public var units: UnitSystem
    /// The travel mode directions last used; nil for the planner's mix.
    public var mode: String?
    public var frequents: [Frequent]
    public var places: [Place]
    public var stops: [Stop]
    public var collections: [Collection]

    public init(server: URL, userId: String, units: UnitSystem, mode: String? = nil, frequents: [Frequent] = [], places: [Place] = [],
                stops: [Stop] = [], collections: [Collection] = []) {
        self.server = server
        self.userId = userId
        self.units = units
        self.mode = mode
        self.frequents = frequents
        self.places = places
        self.stops = stops
        self.collections = collections
    }

    /// Home, else the first frequent: what a trip widget or Directions home shows before it's configured.
    public var home: Frequent? {
        frequents.first { $0.type == "home" } ?? frequents.first
    }
}
