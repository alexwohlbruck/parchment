import Foundation
import ParchmentKit

/// Port of `web/src/lib/guidance/route-tiles.ts`: the tiles along a stretch of route.
nonisolated enum RouteTiles {
    struct Tile: Hashable, Sendable {
        var z: Int
        var x: Int
        var y: Int
    }

    /// Well under a tile's width at any zoom worth fetching ahead.
    static let sampleMeters = 150.0

    /// The tiles at zoom `z` within `reach` metres of the route between `from` and `to`, in travel order.
    static func tiles(_ route: some MeasuredPolyline, from: Double, to: Double, z: Int, reach: Double) -> [Tile] {
        var tiles: [Tile] = []
        var seen = Set<Tile>()
        let end = min(route.length, to)
        var s = max(0, from)
        while true {
            let point = route.point(at: s)
            let dLat = reach / GeoLine.metersPerDegree
            let dLng = dLat / max(0.01, cos(point.lat * .pi / 180))
            let range = TileMath.tileRange(OfflineBounds(west: point.lng - dLng, south: point.lat - dLat, east: point.lng + dLng, north: point.lat + dLat), z)
            for x in range.minX...range.maxX {
                for y in range.minY...range.maxY {
                    let tile = Tile(z: z, x: x, y: y)
                    if seen.insert(tile).inserted { tiles.append(tile) }
                }
            }
            if s >= end { break }
            s = min(end, s + sampleMeters)
        }
        return tiles
    }

    /// When the next burst is due: once the traveller is halfway through the stretch already fetched.
    static func isDue(s: Double, ahead: Double, coveredTo: Double) -> Bool {
        s + ahead / 2 >= coveredTo
    }

    /// How far ahead tiles are fetched for the mode underway, in metres.
    static func ahead(_ mode: String) -> Double {
        switch TravelMode.canonical(mode) {
        case "cycling": 3000
        case "walking": 1200
        default: 8000
        }
    }
}
