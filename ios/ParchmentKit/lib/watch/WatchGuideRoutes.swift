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
            let start = segment.startTime.map(date) ?? .now
            return TimelineSegment(
                id: "\(route.routeId)-\(index)", legIndex: 0, mode: segment.mode, vehicleType: segment.mode, startTime: start,
                endTime: segment.endTime.map(date) ?? start.addingTimeInterval(duration), duration: duration,
                distance: segment.instructions.reduce(0) { $0 + $1.distance }, waitSeconds: segment.waitSeconds, geometry: points,
                ownership: segment.ownership ?? "personal", sharedMobilityDetails: segment.shared, lineName: segment.line?.name,
                lineColor: segment.line?.color, lineTextColor: segment.line?.textColor, headsign: segment.line?.headsign,
                directionLabel: segment.line?.direction, routeType: segment.line?.routeType, transitDetails: segment.transit,
                end: segment.endLabel.map { .object(["label": .string($0)]) },
                raw: ["mode": .string(segment.mode), "instructions": .array(instructions)]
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
            let line = segment.mode == "transit"
                ? WatchGuideRoute.Segment.Line(name: segment.lineName, color: segment.lineColor, textColor: segment.lineTextColor,
                                               routeType: segment.routeType, headsign: segment.headsign, direction: segment.directionLabel)
                : nil
            return WatchGuideRoute.Segment(mode: segment.mode, points: RouteThinning.thin(segment.geometry, tolerance: tolerance).map(pair),
                                           instructions: input.instructions.map(instruction), duration: segment.duration,
                                           startTime: millis(segment.startTime), endTime: millis(segment.endTime), waitSeconds: segment.waitSeconds,
                                           ownership: segment.ownership, endLabel: (segment.end ?? segment.raw["end"])?["label"]?.stringValue,
                                           line: line, transit: segment.transitDetails.map(rideDetails), shared: segment.sharedMobilityDetails)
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

    /// What transit guidance reads from a ride: its trip, stops and their times, and whether they're live.
    static let rideKeys = ["trip", "departureStop", "arrivalStop", "stops", "realTimeData", "delay", "routeOptions"]

    private static func rideDetails(_ details: JSONValue) -> JSONValue {
        guard let object = details.objectValue else { return details }
        return .object(object.filter { rideKeys.contains($0.key) })
    }

    private static func millis(_ date: Date) -> Int64 { Int64((date.timeIntervalSince1970 * 1000).rounded()) }

    private static func date(_ millis: Int64) -> Date { Date(timeIntervalSince1970: Double(millis) / 1000) }

    private static func pair(_ point: Coordinates) -> [Double] { [point.lng, point.lat] }

    private static func coordinates(_ pair: [Double]) -> Coordinates? {
        pair.count >= 2 ? Coordinates(lat: pair[1], lng: pair[0]) : nil
    }
}
