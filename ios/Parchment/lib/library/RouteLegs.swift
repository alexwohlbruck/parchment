import Foundation
import ParchmentKit

/// The web's `route-legs.ts`: which leg of a routed path a point on the map belongs to, for inserting a via-point there.
nonisolated enum RouteLegs {
    /// A waypoint that already sits on the line still counts as reached when it snapped this far away.
    static let anchorSlackMeters = 15.0

    struct Hit: Equatable {
        /// The leg runs from waypoint `leg` to `leg + 1`; a via-point goes in at `leg + 1`.
        var leg: Int
        var point: [Double]
        var meters: Double
    }

    private static func flat(_ origin: [Double]) -> ([Double]) -> (Double, Double) {
        let kx = GeoLine.metersPerDegree * cos(origin[1] * .pi / 180)
        return { p in ((p[0] - origin[0]) * kx, (p[1] - origin[1]) * GeoLine.metersPerDegree) }
    }

    private static func closest(_ a: [Double], _ b: [Double], _ p: [Double]) -> (point: [Double], meters: Double) {
        let project = flat(a)
        let (bx, by) = project(b), (px, py) = project(p)
        let len2 = bx * bx + by * by
        let t = len2 > 0 ? max(0, min(1, (px * bx + py * by) / len2)) : 0
        return ([a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t], hypot(px - t * bx, py - t * by))
    }

    private static func vertexMeters(_ a: [Double], _ b: [Double]) -> Double {
        let (x, y) = flat(a)(b)
        return hypot(x, y)
    }

    /// Cuts a routed path into one piece per leg. Each waypoint is matched to the earliest vertex at least as close as
    /// any later one, searching on from the previous match, so a route that retraces itself still splits in order.
    static func split(_ geometry: [[Double]], _ waypoints: [RouteBody.Waypoint]) -> [[[Double]]] {
        guard waypoints.count >= 2, geometry.count >= 2 else { return [] }
        var anchors = [0]
        for k in 1..<waypoints.count {
            if k == waypoints.count - 1 {
                anchors.append(geometry.count - 1)
                continue
            }
            let target = [waypoints[k].lng, waypoints[k].lat]
            let from = anchors[k - 1]
            let distances = geometry[from...].map { vertexMeters(target, $0) }
            let best = distances.min() ?? 0
            anchors.append(from + (distances.firstIndex { $0 <= best + anchorSlackMeters } ?? 0))
        }
        return anchors.indices.dropFirst().map { k in Array(geometry[anchors[k - 1]...max(anchors[k - 1], anchors[k])]) }
    }

    /// The point on any leg nearest `target`.
    static func nearest(_ legs: [[[Double]]], _ target: [Double]) -> Hit? {
        var hit: Hit?
        for (leg, line) in legs.enumerated() {
            for (a, b) in zip(line, line.dropFirst()) {
                let found = closest(a, b, target)
                if hit == nil || found.meters < hit!.meters { hit = Hit(leg: leg, point: found.point, meters: found.meters) }
            }
        }
        return hit
    }
}
