import Foundation

/// Barrelman's `/isochrone` contract (`server/src/types/isochrone.types.ts`).
nonisolated enum IsochroneMode: String, Codable, CaseIterable, Sendable {
    case walk, bike, car, transit

    /// Longest street contour Barrelman computes (3 h), and transit's (2 h), in seconds.
    static let maxStreetDuration = 10_800
    static let maxTransitDuration = 7_200
    /// Most contours in one request.
    static let maxContours = 8

    var maxDuration: Int { self == .transit ? Self.maxTransitDuration : Self.maxStreetDuration }
}

nonisolated enum IsochroneGeometry: Codable, Equatable, Sendable {
    case polygon([[[Double]]])
    case multiPolygon([[[[Double]]]])

    var polygons: [[[[Double]]]] {
        switch self {
        case .polygon(let rings): [rings]
        case .multiPolygon(let polygons): polygons
        }
    }

    init(polygons: [[[[Double]]]]) {
        self = polygons.count == 1 ? .polygon(polygons[0]) : .multiPolygon(polygons)
    }

    private enum CodingKeys: String, CodingKey { case type, coordinates }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        switch try container.decode(String.self, forKey: .type) {
        case "MultiPolygon": self = .multiPolygon(try container.decode([[[[Double]]]].self, forKey: .coordinates))
        default: self = .polygon(try container.decode([[[Double]]].self, forKey: .coordinates))
        }
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        switch self {
        case .polygon(let rings):
            try container.encode("Polygon", forKey: .type)
            try container.encode(rings, forKey: .coordinates)
        case .multiPolygon(let polygons):
            try container.encode("MultiPolygon", forKey: .type)
            try container.encode(polygons, forKey: .coordinates)
        }
    }
}

nonisolated struct IsochroneFeature: Codable, Equatable, Sendable {
    struct Properties: Codable, Equatable, Sendable {
        var mode: IsochroneMode
        var durationSeconds: Double
        var durationMinutes: Double
        var bucket: Int
        /// Transit only: reachable stops that shaped this contour.
        var stops: Int?
    }

    var properties: Properties
    /// Nil when the contour came back empty.
    var geometry: IsochroneGeometry?
}

nonisolated struct IsochroneResponse: Codable, Sendable {
    struct Collection: Codable, Sendable {
        var features: [IsochroneFeature]
    }

    struct Meta: Codable, Equatable, Sendable {
        var durations: [Double]
        var computeMs: Double
        var reachableStops: Int?
        var truncated: Bool?
    }

    var isochrones: Collection?
    var meta: Meta?
}
