import Foundation

/// Where the route is drawn, from the web's `lib/guidance/route-line.ts`; the paint expressions belong to the map layer.
public nonisolated enum RouteLine {
    /// Half a lane: a driven route without lane geometry runs in its lanes, not on the road's centre line.
    public static let halfLaneMeters = 1.8

    /// The route in its lanes where it has them, else its centreline.
    public static func drawnLine(_ route: NavRoute) -> MeasuredLine {
        route.laneLine ?? route.smoothedLine ?? route.line
    }

    /// Metres right of the drawn line the route is shown: none on a lane line, and none off the road, as walking and
    /// cycling keep to paths.
    public static func drawnOffsetMeters(_ route: NavRoute) -> Double {
        if route.laneLine != nil || route.segments.isEmpty || route.segments.contains(where: { $0.mode != "driving" }) { return 0 }
        return route.drivingSide == .left ? -halfLaneMeters : halfLaneMeters
    }

    /// Where the route is shown at route distance `s`, so the puck rides the line drawn for it.
    public static func drawnPoint(_ route: NavRoute, _ s: Double) -> Coordinates {
        pointBeside(drawnLine(route), s, offset: drawnOffsetMeters(route))
    }

    /// The line's point at `at`, moved `offset` metres to its right.
    public static func pointBeside(_ line: some MeasuredPolyline, _ at: Double, offset: Double = 0) -> Coordinates {
        let p = line.point(at: at)
        return offset != 0 ? Geodesy.offset(p, meters: offset, headingDeg: line.smoothedBearing(at: at, window: 3) + 90) : p
    }
}
