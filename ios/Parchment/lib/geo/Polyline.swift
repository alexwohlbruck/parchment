import Foundation
import ParchmentKit

/// The web's `lib/map/motion/constrained-track.ts` helpers: a vehicle's place on a known shape.
nonisolated struct Polyline: Equatable, Sendable {
    let points: [Coordinates]
    /// Metres at each vertex.
    let cumulative: [Double]
    var totalLength: Double { cumulative.last ?? 0 }

    init(_ points: [Coordinates]) {
        self.points = points
        var cumulative = [0.0]
        for (a, b) in zip(points, points.dropFirst()) { cumulative.append(cumulative[cumulative.count - 1] + Geodesy.distanceMeters(a, b)) }
        self.cumulative = cumulative
    }

    /// The nearest point on the line: its fraction along it in [0, 1], the point, and the bearing of its segment.
    func snap(_ p: Coordinates) -> (fraction: Double, snapped: Coordinates, bearing: Double) {
        guard points.count >= 2, totalLength > 0 else { return (0, p, 0) }
        var best = (d: Double.infinity, fraction: 0.0, snapped: points[0], bearing: 0.0)
        for i in 0..<(points.count - 1) {
            let a = points[i], b = points[i + 1]
            let dx = b.lng - a.lng, dy = b.lat - a.lat
            let lenSq = dx * dx + dy * dy
            let t = lenSq == 0 ? 0 : min(1, max(0, ((p.lng - a.lng) * dx + (p.lat - a.lat) * dy) / lenSq))
            let point = Coordinates(lat: a.lat + dy * t, lng: a.lng + dx * t)
            let d = Geodesy.distanceMeters(p, point)
            if d < best.d {
                best = (d, (cumulative[i] + (cumulative[i + 1] - cumulative[i]) * t) / totalLength, point, Geodesy.bearingDeg(a, b))
            }
        }
        return (min(1, max(0, best.fraction)), best.snapped, best.bearing)
    }

    /// Metres along the line of the point nearest `p`.
    func distance(along p: Coordinates) -> Double { snap(p).fraction * totalLength }

    /// The point `fraction` of the way along.
    func point(at fraction: Double) -> Coordinates {
        guard points.count >= 2, totalLength > 0 else { return points.first ?? Coordinates(lat: 0, lng: 0) }
        let target = min(1, max(0, fraction)) * totalLength
        var lo = 0, hi = points.count - 2
        while lo < hi {
            let mid = (lo + hi) / 2
            if cumulative[mid + 1] < target { lo = mid + 1 } else { hi = mid }
        }
        let length = cumulative[lo + 1] - cumulative[lo]
        let t = length > 0 ? (target - cumulative[lo]) / length : 0
        return Polyline.lerp(points[lo], points[lo + 1], t)
    }

    static func lerp(_ a: Coordinates, _ b: Coordinates, _ t: Double) -> Coordinates {
        let u = min(1, max(0, t))
        return Coordinates(lat: a.lat + (b.lat - a.lat) * u, lng: a.lng + (b.lng - a.lng) * u)
    }
}
