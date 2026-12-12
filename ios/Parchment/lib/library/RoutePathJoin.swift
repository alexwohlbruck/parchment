import Foundation
import ParchmentKit

/// The web's `route-path-join.ts`: which stretches of a route go to the router, how a straight stretch is measured, and
/// how the pieces join back into one path.
nonisolated enum RoutePathJoin {
    struct Run: Equatable, Sendable {
        var straight: Bool
        /// Waypoint indices, inclusive.
        var from: Int
        var to: Int
    }

    /// Metres per second for timing a straight leg, which no router has measured.
    static func straightSpeed(_ mode: String) -> Double {
        switch mode {
        case RouteModes.cycling: 5
        case RouteModes.driving: 11
        default: 1.4
        }
    }

    /// Consecutive legs with the same path mode, in order.
    static func runs(_ waypoints: [RouteBody.Waypoint]) -> [Run] {
        var runs: [Run] = []
        for k in waypoints.indices.dropFirst() {
            let straight = waypoints[k].pathMode == RouteWaypoints.straight
            if let last = runs.last, last.straight == straight {
                runs[runs.count - 1].to = k
            } else {
                runs.append(Run(straight: straight, from: k - 1, to: k))
            }
        }
        return runs
    }

    static func straightPath(_ waypoints: [RouteBody.Waypoint], mode: String) -> TripPath {
        let segments = zip(waypoints, waypoints.dropFirst()).map { from, to -> (JSONValue, Double, Double) in
            let distance = GeoLine.haversineMeters(from.lat, from.lng, to.lat, to.lng)
            let duration = distance / straightSpeed(mode)
            let segment: JSONValue = .object([
                "mode": .string(mode),
                "geometry": .array([.array([.number(from.lng), .number(from.lat)]), .array([.number(to.lng), .number(to.lat)])]),
                "distance": .number(distance), "duration": .number(duration),
            ])
            return (segment, distance, duration)
        }
        return TripPath(geometry: waypoints.map { [$0.lng, $0.lat] }, segments: segments.map(\.0),
                        stats: .init(distance: segments.reduce(0) { $0 + $1.1 }, duration: segments.reduce(0) { $0 + $1.2 }))
    }

    /// Fills gaps by straight-line interpolation along the vertex index, holding the ends.
    static func fillElevation(_ values: [Double?]) -> [Double]? {
        let known = values.indices.filter { values[$0] != nil }
        guard !known.isEmpty else { return nil }
        return values.indices.map { i in
            if let value = values[i] { return value }
            let next = known.first { $0 > i }, prev = known.last { $0 < i }
            guard let prev else { return values[next!]! }
            guard let next else { return values[prev]! }
            let t = Double(i - prev) / Double(next - prev)
            return values[prev]! + (values[next]! - values[prev]!) * t
        }
    }

    static func climb(_ elevation: [Double]) -> (gain: Double, loss: Double) {
        zip(elevation, elevation.dropFirst()).reduce((0, 0)) { total, pair in
            let delta = pair.1 - pair.0
            return delta > 0 ? (total.0 + delta, total.1) : (total.0, total.1 - delta)
        }
    }

    /// Joins consecutive paths into one; the vertex they share is kept once.
    static func join(_ paths: [TripPath]) -> TripPath {
        if paths.count == 1 { return paths[0] }
        var geometry: [[Double]] = []
        var elevation: [Double?] = []
        var routedGain = 0.0, routedLoss = 0.0
        for (p, path) in paths.enumerated() {
            let skip = p > 0 && !geometry.isEmpty ? 1 : 0
            if skip == 1, elevation.last == .some(nil) { elevation[elevation.count - 1] = path.elevation?.first }
            geometry += path.geometry.dropFirst(skip)
            elevation += path.geometry.indices.dropFirst(skip).map { i in path.elevation.flatMap { $0.indices.contains(i) ? $0[i] : nil } }
            routedGain += path.stats.elevationGain ?? 0
            routedLoss += path.stats.elevationLoss ?? 0
        }
        let filled = fillElevation(elevation)
        let straightClimb = paths.contains { $0.elevation == nil } ? filled.map(climb) : nil
        let gain = straightClimb?.gain ?? routedGain, loss = straightClimb?.loss ?? routedLoss
        return TripPath(geometry: geometry, elevation: filled, segments: paths.flatMap(\.segments),
                        stats: .init(distance: paths.reduce(0) { $0 + $1.stats.distance }, duration: paths.reduce(0) { $0 + $1.stats.duration },
                                     elevationGain: gain == 0 ? nil : gain, elevationLoss: loss == 0 ? nil : loss))
    }
}
