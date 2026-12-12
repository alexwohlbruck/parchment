import Foundation

/// The guided leg as 31k's route message carries it, and back: enough to guide on with no request.
public nonisolated enum WatchGuideRoutes {
    /// The whole message stays under this many bytes of JSON.
    public static let maxBytes = 30_000

    public static func make(_ segments: [TimelineSegment], route: NavRoute, routeId: String, planId: String?) -> WatchGuideRoute {
        let steps = route.steps.map {
            WatchGuideRoute.Step(maneuverIcon: $0.instruction.kind.rawValue, text: $0.instruction.text, distanceMeters: $0.instruction.distance)
        }
        var tolerance = RouteThinning.defaultTolerance
        var made = build(segments, route: route, steps: steps, routeId: routeId, planId: planId, tolerance: tolerance)
        for _ in 0..<8 where size(made) > maxBytes {
            tolerance *= 4
            made = build(segments, route: route, steps: steps, routeId: routeId, planId: planId, tolerance: tolerance)
        }
        if size(made) > maxBytes { made.route = [] }
        return made
    }

    /// The leg's segments, or nil for a route sent without its geometry.
    public static func segments(_ route: WatchGuideRoute) -> [TimelineSegment]? {
        guard let geometry = route.geometry, !geometry.isEmpty else { return nil }
        return geometry.enumerated().map { index, segment in
            let points = segment.points.compactMap(coordinates)
            let instructions: [JSONValue] = segment.instructions.map { instruction(json: $0, fallback: points.first) }
            let duration = segment.duration ?? segment.instructions.reduce(0) { $0 + $1.duration }
            return TimelineSegment(
                id: "\(route.routeId)-\(index)", legIndex: 0, mode: segment.mode, vehicleType: segment.mode, startTime: .now,
                endTime: .now.addingTimeInterval(duration), duration: duration, distance: segment.instructions.reduce(0) { $0 + $1.distance },
                geometry: points, raw: ["mode": .string(segment.mode), "instructions": .array(instructions)]
            )
        }
    }

    public static func size(_ route: WatchGuideRoute) -> Int {
        (try? JSONEncoder().encode(route).count) ?? 0
    }

    private static func build(_ segments: [TimelineSegment], route: NavRoute, steps: [WatchGuideRoute.Step], routeId: String, planId: String?,
                              tolerance: Double) -> WatchGuideRoute {
        let geometry = segments.map { segment in
            let input = NavSegmentInput(segment)
            return WatchGuideRoute.Segment(mode: segment.mode, points: RouteThinning.thin(segment.geometry, tolerance: tolerance).map(pair),
                                           instructions: input.instructions.map(instruction), duration: segment.duration)
        }
        return WatchGuideRoute(routeId: routeId, steps: steps, route: RouteThinning.thin(route.points, tolerance: tolerance).map(pair),
                               planId: planId, geometry: geometry)
    }

    private static func instruction(_ step: NavInstruction) -> WatchGuideRoute.Instruction {
        WatchGuideRoute.Instruction(type: step.type, modifier: step.modifier, text: step.text, at: pair(step.coordinate), distance: step.distance,
                                    duration: step.duration, street: step.streetName, exit: step.exitNumber)
    }

    /// The planner's instruction object, as `NavSegmentInput` reads it.
    private static func instruction(json step: WatchGuideRoute.Instruction, fallback: Coordinates?) -> JSONValue {
        var object: [String: JSONValue] = ["type": .string(step.type), "text": .string(step.text), "distance": .number(step.distance),
                                           "duration": .number(step.duration)]
        if let at = step.at.flatMap(coordinates) ?? fallback { object["coordinate"] = .object(["lat": .number(at.lat), "lng": .number(at.lng)]) }
        if let modifier = step.modifier { object["modifier"] = .string(modifier) }
        if let street = step.street { object["streetName"] = .string(street) }
        if let exit = step.exit { object["exitNumber"] = .number(Double(exit)) }
        return .object(object)
    }

    private static func pair(_ point: Coordinates) -> [Double] { [point.lng, point.lat] }

    private static func coordinates(_ pair: [Double]) -> Coordinates? {
        pair.count >= 2 ? Coordinates(lat: pair[1], lng: pair[0]) : nil
    }
}
