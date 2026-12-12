import CoreGraphics
import Foundation

/// A box in degrees.
public nonisolated struct GeoBounds: Codable, Hashable, Sendable {
    public var west: Double
    public var south: Double
    public var east: Double
    public var north: Double

    public init(west: Double, south: Double, east: Double, north: Double) {
        self.west = west
        self.south = south
        self.east = east
        self.north = north
    }

    public func contains(_ point: Coordinates) -> Bool {
        (south...north).contains(point.lat) && (west...east).contains(point.lng)
    }

    public func encloses(_ other: GeoBounds) -> Bool {
        other.west >= west && other.east <= east && other.south >= south && other.north <= north
    }

    /// Whether any of `tile` lies inside.
    public func overlaps(_ tile: TileID) -> Bool {
        let n = pow(2, Double(tile.z))
        let tileWest = Double(tile.x) / n * 360 - 180
        let tileEast = Double(tile.x + 1) / n * 360 - 180
        let tileNorth = atan(sinh(.pi * (1 - 2 * Double(tile.y) / n))) * 180 / .pi
        let tileSouth = atan(sinh(.pi * (1 - 2 * Double(tile.y + 1) / n))) * 180 / .pi
        return tileWest < east && tileEast > west && tileSouth < north && tileNorth > south
    }

    public var corners: [Coordinates] {
        [Coordinates(lat: north, lng: west), Coordinates(lat: south, lng: east)]
    }
}

/// 31l's rules for offline packs: what *Save this area* keeps, the route corridor, refreshing and the storage cap.
public nonisolated enum OfflinePacks {
    public static let areaMargin = 2_000.0
    public static let corridorBuffer = 300.0
    public static let corridorZooms = 13...16
    /// Only routes longer than this get a corridor when their overview opens.
    public static let corridorMinLength = 1_000.0
    public static let corridorCapCellular = 8 * 1024 * 1024
    public static let corridorCapWiFi = 40 * 1024 * 1024
    public static let storageCap: Int64 = 1_000_000_000
    public static let refreshAfter: TimeInterval = 60 * 24 * 60 * 60
    public static let pollInterval: Duration = .seconds(10)

    static let metresPerDegreeLat = 111_320.0
    static let maxMercatorLat = 85.051_128_78
    static let earthCircumference = 40_075_016.686

    /// The map on screen plus `margin` metres on every side.
    public static func saveAreaBounds(_ camera: MapCamera, viewport: CGSize, margin: Double = areaMargin) -> GeoBounds {
        let topLeft = camera.coordinates(at: .zero, in: viewport)
        let bottomRight = camera.coordinates(at: CGPoint(x: viewport.width, y: viewport.height), in: viewport)
        let dLat = margin / metresPerDegreeLat
        let midLat = (topLeft.lat + bottomRight.lat) / 2
        let dLng = margin / (metresPerDegreeLat * max(cos(midLat * .pi / 180), 0.01))
        return GeoBounds(west: max(topLeft.lng - dLng, -180), south: max(bottomRight.lat - dLat, -maxMercatorLat),
                         east: min(bottomRight.lng + dLng, 180), north: min(topLeft.lat + dLat, maxMercatorLat))
    }

    /// Every tile within `buffer` metres of the route at each zoom, nearest the start first, so a corridor cut short
    /// still has the beginning. Nil past `limit` tiles.
    public static func corridorTiles(_ line: [Coordinates], buffer: Double = corridorBuffer, zooms: ClosedRange<Int> = corridorZooms,
                                     limit: Int = .max) -> [TileID]? {
        guard !line.isEmpty else { return [] }
        let points = line.map { (WebMercator.unit($0), $0.lat) }
        var seen = Set<TileID>()
        var tiles: [TileID] = []
        for z in zooms {
            let n = pow(2, Double(z))
            func index(_ unit: Double) -> Int { min(max(Int(floor(unit * n)), 0), Int(n) - 1) }
            func mark(_ p: CGPoint, lat: Double) -> Bool {
                let r = buffer / (earthCircumference * cos(lat * .pi / 180))
                for y in index(p.y - r)...index(p.y + r) {
                    for x in index(p.x - r)...index(p.x + r) where seen.insert(TileID(z: z, x: x, y: y)).inserted {
                        tiles.append(TileID(z: z, x: x, y: y))
                    }
                }
                return tiles.count <= limit
            }
            for (i, (a, latA)) in points.enumerated() {
                guard mark(a, lat: latA) else { return nil }
                guard i + 1 < points.count else { continue }
                let (b, latB) = points[i + 1]
                let steps = Int(ceil(max(abs(b.x - a.x), abs(b.y - a.y)) * n * 2))
                for s in stride(from: 1, to: steps, by: 1) {
                    let t = Double(s) / Double(steps)
                    let p = CGPoint(x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t)
                    guard mark(p, lat: latA + (latB - latA) * t) else { return nil }
                }
            }
        }
        return tiles
    }

    /// Metres along `line`.
    public static func length(_ line: [Coordinates]) -> Double {
        zip(line, line.dropFirst()).reduce(0) { $0 + $1.0.meters(to: $1.1) }
    }

    /// A pack drawn from an older map is refreshed once it has been kept 60 days.
    public static func needsRefresh(packVersion: String, current: String?, downloadedAt: Date, now: Date = .now) -> Bool {
        guard let current else { return false }
        return packVersion != current && now.timeIntervalSince(downloadedAt) > refreshAfter
    }

    /// One kept pack, as the storage cap weighs it.
    public struct Stored: Equatable, Sendable {
        public var id: String
        public var bytes: Int64
        public var usedAt: Date

        public init(id: String, bytes: Int64, usedAt: Date) {
            self.id = id
            self.bytes = bytes
            self.usedAt = usedAt
        }
    }

    /// The packs to delete, oldest unused first, so `incoming` fits under `cap`; `keep` is never chosen.
    public static func toEvict(_ packs: [Stored], incoming: Int64, cap: Int64 = storageCap, keep: String? = nil) -> [String] {
        var total = packs.reduce(incoming) { $0 + $1.bytes }
        guard total > cap else { return [] }
        var out: [String] = []
        for pack in packs.filter({ $0.id != keep }).sorted(by: { $0.usedAt < $1.usedAt }) where total > cap {
            out.append(pack.id)
            total -= pack.bytes
        }
        return out
    }
}
