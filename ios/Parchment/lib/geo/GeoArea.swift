import Foundation

/// turf's `area`: spherical polygon area in square metres, so the apps and the web give the same figure.
nonisolated enum GeoArea {
    private static let radius = 6_378_137.0

    /// A ring of `[lng, lat]` pairs, closed or not; the sign follows its winding.
    static func ring(_ coords: [[Double]]) -> Double {
        var ring = coords
        if let first = ring.first, let last = ring.last, first != last { ring.append(first) }
        let n = ring.count - 1
        guard n > 2 else { return 0 }
        let rad = Double.pi / 180
        var total = 0.0
        for i in 0..<n {
            let lower = ring[i]
            let middle = ring[i + 1 == n ? 0 : i + 1]
            let upper = ring[i + 2 >= n ? (i + 2) % n : i + 2]
            total += (upper[0] * rad - lower[0] * rad) * sin(middle[1] * rad)
        }
        return total * radius * radius / 2
    }

    /// Outer ring first, then holes.
    static func polygon(_ rings: [[[Double]]]) -> Double {
        guard let outer = rings.first else { return 0 }
        return rings.dropFirst().reduce(abs(ring(outer))) { $0 - abs(ring($1)) }
    }

    static func multiPolygon(_ polygons: [[[[Double]]]]) -> Double {
        polygons.reduce(0) { $0 + polygon($1) }
    }
}
