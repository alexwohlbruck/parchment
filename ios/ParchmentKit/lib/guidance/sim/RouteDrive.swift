#if DEBUG
import Foundation

// The web's `dev/gpx-simulator/route-drive.ts`: a plausible trip along a route that follows the limit, slows for
// curves, stops at some turns, and accelerates and brakes within the mode's limits.

public nonisolated struct DriveProfile: Equatable, Sendable {
    public var cruise: Double
    public var lateralAccel: Double
    public var accel: Double
    public var decel: Double
    /// Chance of stopping at each turn, as at a light or stop sign.
    public var stopChance: Double
    public var maxStopSec: Double
    /// Grid spacing, metres.
    public var step: Double

    public static let profiles: [String: DriveProfile] = [
        "driving": DriveProfile(cruise: 13.4, lateralAccel: 2.5, accel: 2, decel: 2.5, stopChance: 0.5, maxStopSec: 25, step: 2),
        "cycling": DriveProfile(cruise: 5.5, lateralAccel: 1.5, accel: 0.8, decel: 1.5, stopChance: 0.3, maxStopSec: 15, step: 1),
        "walking": DriveProfile(cruise: 1.4, lateralAccel: 10, accel: 0.5, decel: 1, stopChance: 0.2, maxStopSec: 20, step: 1),
        "transit": DriveProfile(cruise: 11, lateralAccel: 2, accel: 1, decel: 1.3, stopChance: 0, maxStopSec: 0, step: 2),
    ]

    public static func of(_ mode: String) -> DriveProfile {
        profiles[mode] ?? profiles["driving"]!
    }
}

public nonisolated enum RouteDrive {
    private static let turnModifiers: Set<String> = ["left", "right", "u-turn"]
    /// Getting in or out of a vehicle, docking a bike.
    private static let modeChangeSec = 20.0
    private static let curveProbe = 10.0
    private static let minRollingSpeed = 0.3

    private static func speedLimit(_ route: NavRoute, _ s: Double, _ profile: DriveProfile, _ mode: String) -> Double {
        guard mode == "driving", let edge = route.edge(at: s), let kmh = edge.speedLimit ?? edge.averageSpeed, kmh != 0 else { return profile.cruise }
        return kmh / 3.6 * 0.95
    }

    private static func curveSpeed(_ route: NavRoute, _ s: Double, _ profile: DriveProfile) -> Double {
        let before = route.bearing(at: max(0, s - curveProbe))
        let after = route.bearing(at: min(route.length, s + curveProbe))
        let turn = abs(Bearing.delta(before, after)) * .pi / 180
        guard turn >= 0.05 else { return .infinity }
        return (profile.lateralAccel * 2 * curveProbe / turn).squareRoot()
    }

    /// Drives each segment with its own mode's profile; `fallbackMode` covers the rest. Join part-way and already
    /// moving with `startS` and `startSpeed`, as after a reroute; `stops` are dwells, as at transit stops.
    public static func synthesize(_ route: NavRoute, fallbackMode: String, startTimeMs: Double, seed: UInt32 = 1,
                           startS: Double = 0, startSpeed: Double = 0, stops: [(s: Double, sec: Double)] = []) -> [SimPoint] {
        var random = SeededRandom(seed: seed)
        let finest = (route.segments.map { DriveProfile.of($0.mode).step } + [DriveProfile.of(fallbackMode).step]).min() ?? 1
        let n = max(2, Int((route.length / finest).rounded(.up)) + 1)
        let ds = route.length / Double(n - 1)
        var limit = [Double](repeating: 0, count: n)
        var dwell = [Double](repeating: 0, count: n)
        var profiles = [DriveProfile]()
        profiles.reserveCapacity(n)
        let index = { (s: Double) in min(n - 1, Int((s / ds).rounded())) }

        for i in 0..<n {
            let s = Double(i) * ds
            let mode = route.segment(at: s)?.mode ?? fallbackMode
            let profile = DriveProfile.of(mode)
            profiles.append(profile)
            limit[i] = min(speedLimit(route, s, profile, mode), curveSpeed(route, s, profile))
        }
        for step in route.steps {
            guard let modifier = step.instruction.modifier, turnModifiers.contains(modifier), step.startDistance > 0 else { continue }
            let i = index(step.startDistance)
            if random.next() >= profiles[i].stopChance { continue }
            limit[i] = 0
            dwell[i] = 3 + random.next() * (profiles[i].maxStopSec - 3)
        }
        for segment in route.segments.dropFirst() {
            let i = index(segment.startDistance)
            limit[i] = 0
            dwell[i] = modeChangeSec
        }
        for stop in stops {
            let i = index(stop.s)
            limit[i] = 0
            dwell[i] = max(dwell[i], stop.sec)
        }
        let first = min(n - 2, max(0, Int((startS / ds).rounded())))
        limit[first] = startSpeed
        limit[n - 1] = 0

        var v = limit
        for i in (first + 1)..<n { v[i] = min(v[i], (v[i - 1] * v[i - 1] + 2 * profiles[i].accel * ds).squareRoot()) }
        for i in stride(from: n - 2, through: 0, by: -1) { v[i] = min(v[i], (v[i + 1] * v[i + 1] + 2 * profiles[i].decel * ds).squareRoot()) }

        var points: [SimPoint] = []
        var t = startTimeMs
        let push = { (i: Int, speed: Double) in
            let s = Double(i) * ds
            let p = route.point(at: s)
            points.append(SimPoint(lat: p.lat, lng: p.lng, timeMs: t, speed: speed, heading: speed > 0.5 ? route.bearing(at: s) : nil))
        }

        push(first, v[first])
        for i in (first + 1)..<n {
            t += ds / max(minRollingSpeed, (v[i - 1] + v[i]) / 2) * 1000
            push(i, v[i])
            if dwell[i] > 0 {
                t += dwell[i] * 1000
                push(i, 0)
            }
        }
        return points
    }

    /// Leaves the route: turns off by `turnDeg` and keeps going straight, ignoring roads.
    public static func detour(from: SimPoint, startTimeMs: Double, turnDeg: Double = 75, meters: Double = 400, speed: Double? = nil) -> [SimPoint] {
        let speed = speed ?? max(4, from.speed)
        let heading = ((from.heading ?? 0) + turnDeg + 360).truncatingRemainder(dividingBy: 360)
        return stride(from: 0.0, through: meters, by: 2).map { d in
            let p = Geodesy.offset(from.coordinates, meters: d, headingDeg: heading)
            return SimPoint(lat: p.lat, lng: p.lng, timeMs: startTimeMs + d / speed * 1000, speed: speed, heading: heading)
        }
    }
}
#endif
