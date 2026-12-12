import Foundation

/// The web's `lib/geo/geo-line.ts` and `geo-densify.ts`: distance along `[lng, lat]` polylines, and cutting them.
public nonisolated enum GeoLine {
    /// Flat-earth metres in one degree of longitude at the equator (`METERS_PER_DEGREE`).
    public static let metersPerDegree = 111_320.0
    /// Metres in one degree of latitude, as the projections use.
    public static let metersPerDegreeLat = 110_540.0

    public static func haversineMeters(_ lat1: Double, _ lng1: Double, _ lat2: Double, _ lng2: Double) -> Double {
        let r = 6_371_000.0, rad = Double.pi / 180
        let dLat = (lat2 - lat1) * rad, dLng = (lng2 - lng1) * rad
        let a = pow(sin(dLat / 2), 2) + cos(lat1 * rad) * cos(lat2 * rad) * pow(sin(dLng / 2), 2)
        return 2 * r * asin(sqrt(a))
    }

    /// Cumulative distance along a line, the length a `line-progress` gradient spans.
    public static func length(_ points: [Coordinates]) -> Double {
        zip(points, points.dropFirst()).reduce(0) { $0 + haversineMeters($1.0.lat, $1.0.lng, $1.1.lat, $1.1.lng) }
    }

    /// Where `point` falls on one segment, flat at these scales: the clamped fraction along it and the squared metres off.
    private static func project(_ a: [Double], _ b: [Double], lat: Double, lng: Double, kxLat: Double) -> (t: Double, d2: Double) {
        let kx = metersPerDegree * cos(kxLat * .pi / 180)
        let ky = metersPerDegreeLat
        let dx = (b[0] - a[0]) * kx, dy = (b[1] - a[1]) * ky
        let px = (lng - a[0]) * kx, py = (lat - a[1]) * ky
        let len2 = dx * dx + dy * dy
        let t = len2 > 0 ? max(0, min(1, (px * dx + py * dy) / len2)) : 0
        let ddx = px - t * dx, ddy = py - t * dy
        return (t, ddx * ddx + ddy * ddy)
    }

    /// Metres from the point to the nearest point on the line, scaled at the point's latitude (`stopShapeDistances`).
    public static func distanceToLine(_ coords: [[Double]], lat: Double, lng: Double) -> Double {
        var best = Double.infinity
        for (a, b) in zip(coords, coords.dropFirst()) {
            best = min(best, project(a, b, lat: lat, lng: lng, kxLat: lat).d2)
        }
        return best.squareRoot()
    }

    /// Metres along the line of the point on it nearest `lat, lng`.
    public static func projectAlong(_ coords: [[Double]], lat: Double, lng: Double) -> Double {
        var cumulative = 0.0, best = Double.infinity, along = 0.0
        for (a, b) in zip(coords, coords.dropFirst()) {
            let length = haversineMeters(a[1], a[0], b[1], b[0])
            let hit = project(a, b, lat: lat, lng: lng, kxLat: a[1])
            if hit.d2 < best {
                best = hit.d2
                along = cumulative + length * hit.t
            }
            cumulative += length
        }
        return along
    }

    /// The part of the line between two distances along it, both cut ends interpolated; empty when the span is.
    public static func slice(_ coords: [[Double]], from: Double, to: Double) -> [[Double]] {
        guard coords.count >= 2, to > from else { return [] }
        let lerp = { (a: [Double], b: [Double], f: Double) in [a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f] }
        var out: [[Double]] = []
        var cumulative = 0.0
        for (a, b) in zip(coords, coords.dropFirst()) {
            let length = haversineMeters(a[1], a[0], b[1], b[0])
            let end = cumulative + length
            if end > from && cumulative < to {
                if out.isEmpty { out.append(length > 0 ? lerp(a, b, max(0, (from - cumulative) / length)) : a) }
                if end >= to {
                    out.append(length > 0 ? lerp(a, b, min(1, (to - cumulative) / length)) : b)
                    return out
                }
                out.append(b)
            }
            cumulative = end
        }
        return out
    }

    /// No segment longer than `maxMeters`, so a sparse shape keeps a vertex in every tile it crosses.
    public static func densify(_ coords: [[Double]], maxMeters: Double = 120) -> [[Double]] {
        guard let first = coords.first, coords.count >= 2 else { return coords }
        var out = [first]
        for (a, b) in zip(coords, coords.dropFirst()) {
            let meters = haversineMeters(a[1], a[0], b[1], b[0])
            if meters > maxMeters {
                let steps = Int((meters / maxMeters).rounded(.up))
                for step in 1..<steps {
                    let f = Double(step) / Double(steps)
                    out.append([a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f])
                }
            }
            out.append(b)
        }
        return out
    }
}
