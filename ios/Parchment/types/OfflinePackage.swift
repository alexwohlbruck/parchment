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
    static let edgeStride = 6
}
