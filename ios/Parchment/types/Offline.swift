import Foundation
import ParchmentKit

/// `[west, south, east, north]` in degrees, encoded as the web's array.
nonisolated struct OfflineBounds: Codable, Equatable, Hashable, Sendable {
    var west: Double
    var south: Double
    var east: Double
    var north: Double

    init(west: Double, south: Double, east: Double, north: Double) {
        self.west = west
        self.south = south
        self.east = east
        self.north = north
    }

    init(from decoder: Decoder) throws {
        var container = try decoder.unkeyedContainer()
        west = try container.decode(Double.self)
        south = try container.decode(Double.self)
        east = try container.decode(Double.self)
        north = try container.decode(Double.self)
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.unkeyedContainer()
        try container.encode(west)
        try container.encode(south)
        try container.encode(east)
        try container.encode(north)
    }

    var center: Coordinates { Coordinates(lat: (south + north) / 2, lng: (west + east) / 2) }

    func contains(_ point: Coordinates) -> Bool {
        point.lng >= west && point.lng <= east && point.lat >= south && point.lat <= north
    }

    static func around(_ points: [Coordinates]) -> OfflineBounds? {
        guard let first = points.first else { return nil }
        return points.dropFirst().reduce(OfflineBounds(west: first.lng, south: first.lat, east: first.lng, north: first.lat)) {
            OfflineBounds(west: min($0.west, $1.lng), south: min($0.south, $1.lat), east: max($0.east, $1.lng), north: max($0.north, $1.lat))
        }
    }
}

nonisolated enum OfflineSourceKind: String, Codable, Sendable {
    case vector, raster
    case rasterDem = "raster-dem"
}

/// One tile pyramid an area can save.
nonisolated struct OfflineSource: Codable, Equatable, Hashable, Sendable {
    var kind: OfflineSourceKind
    var tiles: [String]
    var minzoom: Int
    var maxzoom: Int
    var bounds: OfflineBounds?
    /// Manifests saved alongside, only when the source reaches the area.
    var files: [String]?
    /// The runtime source's own maxzoom, which the region style keeps so the engine covers what the map asks for.
    var styleMaxzoom: Int?
    var tileSize: Int?
    var encoding: String?
}

/// Something the user can choose to save: the map itself, 3D terrain, or a layer.
nonisolated struct OfflineLayerOption: Equatable, Identifiable, Sendable {
    var id: String
    var name: String
    var icon: String?
    var sources: [OfflineSource]
    /// Single files besides the tiles, counted toward the plan exactly as the web counts them.
    var files: [String]
    var required = false
}

nonisolated enum OfflinePackageKind: String, Codable, CaseIterable, Sendable {
    case places, timetable, streets
}

nonisolated struct OfflinePackageRef: Codable, Equatable, Hashable, Sendable {
    var kind: OfflinePackageKind
    var url: String
}

nonisolated enum OfflineRegionStatus: String, Codable, Sendable {
    case downloading, paused, ready, failed
}

/// A pack of the area's tiles, split by the zoom its sources stop at.
nonisolated enum OfflinePart: String, Codable, CaseIterable, Sendable {
    case tiles, terrain, raster

    var zooms: ClosedRange<Double> {
        switch self {
        case .tiles: 0...16
        case .terrain: 0...12
        case .raster: 0...15
        }
    }
}

/// A saved area (`OfflineRegion`), with the server it belongs to and the packs it has.
nonisolated struct OfflineRegion: Codable, Equatable, Identifiable, Sendable {
    struct LayerRef: Codable, Equatable, Hashable, Sendable {
        var id: String
        var name: String
    }

    var id: String
    var server: String
    var name: String
    var bounds: OfflineBounds
    var layers: [LayerRef]
    var parts: [OfflinePart]
    var packages: [OfflinePackageRef]?
    var timetableUntil: String?
    var timetableSavedAt: String?
    var keepUntil: String?
    var status: OfflineRegionStatus
    var total: Int
    var saved: Int
    var failed: Int
    var bytes: Int
    var estimatedBytes: Int?
    var createdAt: String
    var updatedAt: String

    var packageKinds: Set<OfflinePackageKind> { Set((packages ?? []).map(\.kind)) }
}
