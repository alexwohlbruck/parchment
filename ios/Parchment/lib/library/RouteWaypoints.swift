import Foundation

/// The web's `route-waypoints.ts` and `route-turnarounds.ts`: edits to a route's waypoint list. Each waypoint carries the
/// path mode of the leg arriving at it, so every edit keeps legs attached to the right points.
nonisolated enum RouteWaypoints {
    typealias Waypoint = RouteBody.Waypoint

    static let straight = "straight"
    static let snap = "snap"

    private static func samePoint(_ a: Waypoint, _ b: Waypoint) -> Bool { a.lat == b.lat && a.lng == b.lng }

    static func isClosedLoop(_ waypoints: [Waypoint]) -> Bool {
        waypoints.count >= 3 && samePoint(waypoints[0], waypoints[waypoints.count - 1])
    }

    /// A copy whose arriving leg is drawn as `pathMode`; snap is the default and left implicit.
    static func withPathMode(_ waypoint: Waypoint, _ pathMode: String?) -> Waypoint {
        var copy = waypoint
        copy.pathMode = pathMode == straight ? straight : nil
        return copy
    }

    private static func startOf(_ waypoint: Waypoint) -> Waypoint { withPathMode(waypoint, nil) }

    /// Inserts `point` at `index`; both halves of the split leg keep that leg's mode.
    static func insert(_ waypoints: [Waypoint], at index: Int, _ point: Waypoint) -> [Waypoint] {
        let at = max(0, min(index, waypoints.count))
        let inherited = at > 0 && at < waypoints.count ? waypoints[at].pathMode : nil
        var out = waypoints
        out.insert(withPathMode(point, inherited), at: at)
        if at == 0, out.count > 1 { out[1] = withPathMode(out[1], snap) }
        return out
    }

    /// The merged leg keeps the mode of the leg arriving at the next point. Removing either end of a loop moves its
    /// start to the next point and keeps it closed.
    static func remove(_ waypoints: [Waypoint], at index: Int) -> [Waypoint] {
        let last = waypoints.count - 1
        guard index >= 0, index <= last else { return waypoints }
        if isClosedLoop(waypoints), index == 0 || index == last {
            let core = Array(waypoints[1..<last])
            if core.count < 2 { return core.map(startOf) }
            return [startOf(core[0])] + core.dropFirst() + [withPathMode(core[0], waypoints[last].pathMode)]
        }
        var out = waypoints
        out.remove(at: index)
        if index == 0, !out.isEmpty { out[0] = startOf(out[0]) }
        return out
    }

    static func reversed(_ waypoints: [Waypoint]) -> [Waypoint] {
        let n = waypoints.count
        return waypoints.indices.map { j in
            j == 0 ? startOf(waypoints[n - 1]) : withPathMode(waypoints[n - 1 - j], waypoints[n - j].pathMode)
        }
    }

    /// Appends the way back to the start, each return leg drawn like its outbound twin.
    static func outAndBack(_ waypoints: [Waypoint]) -> [Waypoint] {
        guard waypoints.count >= 2 else { return waypoints }
        let back = stride(from: waypoints.count - 2, through: 0, by: -1).map { k in withPathMode(waypoints[k], waypoints[k + 1].pathMode) }
        return waypoints + back
    }

    /// Rotates a closed loop so it starts and ends at `index`.
    static func startLoop(_ waypoints: [Waypoint], at index: Int) -> [Waypoint] {
        let last = waypoints.count - 1
        guard isClosedLoop(waypoints), index > 0, index < last else { return waypoints }
        let core = Array(waypoints[0..<last])
        func arriving(_ k: Int) -> String? { (k == 0 ? waypoints[last] : waypoints[k]).pathMode }
        let rotated = core.indices.map { k -> Waypoint in
            let source = (index + k) % core.count
            return k == 0 ? startOf(core[source]) : withPathMode(core[source], arriving(source))
        }
        return rotated + [withPathMode(core[index], arriving(index))]
    }

    /// Inner waypoints where the route bends back on itself by at least this much: the apex of an out-and-back.
    static let reversalDegrees = 150.0

    static func turnarounds(_ w: [Waypoint]) -> [Int] {
        func vector(_ p: Waypoint, _ q: Waypoint) -> (Double, Double) {
            let midLat = (p.lat + q.lat) / 2 * .pi / 180
            return ((q.lng - p.lng) * cos(midLat), q.lat - p.lat)
        }
        func angle(_ u: (Double, Double), _ v: (Double, Double)) -> Double {
            let mu = hypot(u.0, u.1), mv = hypot(v.0, v.1)
            guard mu > 0, mv > 0 else { return 0 }
            return acos(max(-1, min(1, (u.0 * v.0 + u.1 * v.1) / (mu * mv)))) * 180 / .pi
        }
        guard w.count >= 3 else { return [] }
        return (1..<(w.count - 1)).filter { angle(vector(w[$0 - 1], w[$0]), vector(w[$0], w[$0 + 1])) >= reversalDegrees }
    }
}
