import Foundation
import ParchmentKit

// Mirrors `server/src/types/offline-package.types.ts`: the per-area packages that answer search, departures and
// directions with no connection.

nonisolated enum OfflinePackageFormat {
    static let version = 1
}

nonisolated struct PackagePlace: Codable, Sendable, Equatable {
    struct Address: Codable, Sendable, Equatable {
        var housenumber: String?
        var street: String?
        var unit: String?
        var city: String?
        var state: String?
        var postcode: String?
    }

    struct TransitRoute: Codable, Sendable, Equatable {
        var shortName: String
        var color: String?
        var type: Int
    }

    struct Transit: Codable, Sendable, Equatable {
        var feedId: String
        var stopId: String
        var routes: [TransitRoute]
    }

    var id: String
    var name: String
    var category: String?
    var lng: Double
    var lat: Double
    var address: Address?
    var hours: String?
    var phone: String?
    var website: String?
    var transit: Transit?
    var placeType: String?
    var icon: String?
    var iconPack: String?
}

nonisolated struct PlacesPackage: Decodable, Sendable {
    var version: Int
    var places: [PackagePlace]
}

nonisolated struct TimetablePackage: Decodable, Sendable {
    struct Feed: Decodable, Sendable {
        var id: String
        var timezone: String
    }

    struct Stop: Decodable, Sendable {
        var feed: Int
        var stopId: String
        var name: String
        var lng: Double
        var lat: Double
        var parent: Int?
    }

    struct Route: Decodable, Sendable {
        var feed: Int
        var routeId: String
        var shortName: String
        var longName: String
        var type: Int
        var color: String?
        var textColor: String?
        var agency: String?
    }

    struct Pattern: Decodable, Sendable {
        var route: Int
        var headsign: String
        var directionId: Int?
        var stops: [Int]
    }

    struct Trip: Decodable, Sendable {
        var pattern: Int
        var tripId: String
        var days: Int
        var times: [Int]
    }

    var version: Int
    var bounds: [Double]
    var startDate: String
    var days: Int
    var feeds: [Feed]
    var stops: [Stop]
    var routes: [Route]
    var patterns: [Pattern]
    var trips: [Trip]
    var transfers: [[Int]]
}

nonisolated struct StreetsPackage: Decodable, Sendable {
    var version: Int
    var bounds: [Double]
    var nodes: [Int]
    var edges: [Int]
    var shapes: [Int]
    var names: [String]
    /// `driving` for a route corridor; absent for a saved area's walk and bike graph.
    var profile: String?
    /// Flat records of `StreetFlags.restrictionStride`: from edge, to edge, kind (0 no, 1 only).
    var restrictions: [Int] = []
    var structures: [JSONValue]?

    init(version: Int, bounds: [Double], nodes: [Int], edges: [Int], shapes: [Int], names: [String], profile: String? = nil,
         restrictions: [Int] = []) {
        self.version = version
        self.bounds = bounds
        self.nodes = nodes
        self.edges = edges
        self.shapes = shapes
        self.names = names
        self.profile = profile
        self.restrictions = restrictions
    }

    private enum CodingKeys: String, CodingKey { case version, bounds, nodes, edges, shapes, names, profile, restrictions, structures }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(version: try c.decode(Int.self, forKey: .version), bounds: try c.decode([Double].self, forKey: .bounds),
                  nodes: try c.decode([Int].self, forKey: .nodes), edges: try c.decode([Int].self, forKey: .edges),
                  shapes: try c.decode([Int].self, forKey: .shapes), names: try c.decode([String].self, forKey: .names),
                  profile: try c.decodeIfPresent(String.self, forKey: .profile),
                  restrictions: try c.decodeIfPresent([Int].self, forKey: .restrictions) ?? [])
        structures = try c.decodeIfPresent([JSONValue].self, forKey: .structures)
    }
}

nonisolated enum StreetFlags {
    static let foot = 1
    static let bike = 2
    static let bikeForwardOnly = 4
    static let bikeBackwardOnly = 8
    static let steps = 16
    static let bikeLane = 32
    static let carFree = 64
    static let busy = 128
    static let car = 256
    static let carForwardOnly = 512
    static let carBackwardOnly = 1024
    static let roadClassShift = 11
    static let roadClassMask = 0xF
    static let maxspeedShift = 15
    static let maxspeedMask = 0xFF
    static let edgeStride = 6
    static let restrictionStride = 3
    static let restrictionNo = 0
    static let restrictionOnly = 1
}

/// `STREET_FLAGS` road classes, in bits 11–14 of a driving edge's flags.
nonisolated enum RoadClass {
    static let other = 0
    static let motorway = 1
    static let trunk = 2
    static let primary = 3
    static let secondary = 4
    static let tertiary = 5
    static let unclassified = 6
    static let residential = 7
    static let livingStreet = 8
    static let service = 9
    static let link = 10
}
