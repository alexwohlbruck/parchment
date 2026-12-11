import Foundation

/// Port of `tile-math.ts`: which tiles a source has over an area.
nonisolated enum TileMath {
    private static let maxLat = 85.0511287798

    struct TileRange: Equatable {
        var z: Int
        var minX: Int
        var maxX: Int
        var minY: Int
        var maxY: Int

        var count: Int { (maxX - minX + 1) * (maxY - minY + 1) }
    }

    static func lngToTileX(_ lng: Double, _ z: Int) -> Int {
        let n = pow(2, Double(z))
        return min(Int(n) - 1, max(0, Int(floor((lng + 180) / 360 * n))))
    }

    static func latToTileY(_ lat: Double, _ z: Int) -> Int {
        let n = pow(2, Double(z))
        let rad = max(-maxLat, min(maxLat, lat)) * .pi / 180
        let y = Int(floor((1 - log(tan(rad) + 1 / cos(rad)) / .pi) / 2 * n))
        return min(Int(n) - 1, max(0, y))
    }

    static func intersect(_ a: OfflineBounds, _ b: OfflineBounds?) -> OfflineBounds? {
        guard let b else { return a }
        let area = OfflineBounds(west: max(a.west, b.west), south: max(a.south, b.south), east: min(a.east, b.east), north: min(a.north, b.north))
        return area.west < area.east && area.south < area.north ? area : nil
    }

    static func tileRange(_ bounds: OfflineBounds, _ z: Int) -> TileRange {
        TileRange(z: z, minX: lngToTileX(bounds.west, z), maxX: lngToTileX(bounds.east, z),
                  minY: latToTileY(bounds.north, z), maxY: latToTileY(bounds.south, z))
    }

    static func countTilesByZoom(_ source: OfflineSource, _ bounds: OfflineBounds) -> [(z: Int, count: Int)] {
        guard let area = intersect(bounds, source.bounds), source.minzoom <= source.maxzoom else { return [] }
        return (source.minzoom...source.maxzoom).map { (z: $0, count: tileRange(area, $0).count) }
    }

    /// Fills a template the way MapLibre does, including its subdomain pick.
    static func tileUrl(_ templates: [String], z: Int, x: Int, y: Int) -> String {
        templates[(x + y) % templates.count]
            .replacingOccurrences(of: "{z}", with: String(z))
            .replacingOccurrences(of: "{x}", with: String(x))
            .replacingOccurrences(of: "{y}", with: String(y))
            .replacingOccurrences(of: "{-y}", with: String(Int(pow(2, Double(z))) - 1 - y))
    }

    /// Templates with placeholders other than z/x/y can't be enumerated.
    static func isEnumerableTemplate(_ template: String) -> Bool {
        template.firstMatch(of: /\{(?!z\}|x\}|y\}|-y\})[^}]*\}/) == nil
    }

    /// Approximate east-west width at the middle, in kilometres.
    static func boundsWidthKm(_ bounds: OfflineBounds) -> Double {
        let midLat = (bounds.south + bounds.north) / 2
        return (bounds.east - bounds.west) * 111.32 * cos(midLat * .pi / 180)
    }
}
