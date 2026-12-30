import Foundation
import ParchmentKit

/// A driving reroute from the trip's corridor (14i), as a patch for the segment being driven.
nonisolated enum CorridorReroute {
    /// The local route for segment `index` of `route` from `fix`, through `reroute` (the corridor's router); nil off it.
    @MainActor
    static func patch(route: NavRoute, index: Int, segment: TimelineSegment, fromS: Double, fix: Fix, destination: Coordinates,
                      translate: Translator = appTranslate,
                      reroute: (LocalRerouteRequest) async -> LocalReroute?) async -> [String: JSONValue]? {
        guard TravelMode.canonical(segment.mode) == "driving", route.segments.indices.contains(index) else { return nil }
        let navSegment = route.segments[index]
        let req = request(route: route, segment: navSegment, plannedSeconds: navSegment.movingSec ?? segment.duration, fromS: fromS,
                          fix: fix, destination: destination)
        guard let local = await reroute(req) else { return nil }
        return patch(local, request: req, segment: segment, translate: translate)
    }

    static func request(route: NavRoute, segment: NavSegment, plannedSeconds: Double, fromS: Double, fix: Fix,
                        destination: Coordinates) -> LocalRerouteRequest {
        let length = max(1, segment.endDistance - segment.startDistance)
        let end = segment.endDistance
        return LocalRerouteRequest(position: fix.position, heading: fix.heading, speed: fix.speed, route: route,
                                   fromS: max(segment.startDistance, fromS), toS: end,
                                   secondsAfter: { plannedSeconds * max(0, end - $0) / length }, destination: destination,
                                   segmentStart: segment.startDistance)
    }

    /// The corridor route's own maneuvers, then the old ones past the rejoin.
    static func patch(_ local: LocalReroute, request: LocalRerouteRequest, segment: TimelineSegment,
                      translate: Translator = appTranslate) -> [String: JSONValue] {
        let old = (segment.raw["instructions"]?.arrayValue ?? []).compactMap(\.objectValue)
        let placed = place(old, request: request)
        let rejoinS = local.rejoinS
        let kept = rejoinS.map { s in placed.filter { $0.s > s + 1 } } ?? []
        let onto = rejoinS.flatMap { s in placed.last { $0.s <= s }?.instruction ?? old.first }
        let remaining = rejoinS.map(request.secondsAfter) ?? 0

        var steps: [JSONValue] = local.maneuvers.enumerated().map { i, m in
            guard let rejoinS, i == local.maneuvers.count - 1 else { return json(m, translate: translate) }
            let next = kept.first?.s ?? request.toS
            var rejoin = m
            rejoin.streetName = onto?["streetName"]?.stringValue
            rejoin.distance = next - rejoinS
            rejoin.duration = remaining - request.secondsAfter(next)
            return json(rejoin, translate: translate)
        }
        steps += kept.map { .object($0.instruction) }

        var patch: [String: JSONValue] = [
            "mode": .string("driving"),
            "duration": .number(local.seconds + remaining),
            "distance": .number(local.distance + (rejoinS.map { request.toS - $0 } ?? 0)),
            "geometry": .array(local.points.map(point)),
            "instructions": .array(steps),
            "edgeSegments": .array(rejoinS.map { keptEdges(segment, request: request, rejoinS: $0, localDistance: local.distance) } ?? []),
            "hazards": .array([]),
        ]
        var structures = local.structures
        if let rejoinS, let prior = segment.raw["structures"]?.arrayValue {
            let tail = prior.compactMap { StreetGraph.traversed($0, from: rejoinS - request.segmentStart,
                                                                 until: request.toS - request.segmentStart, offset: local.distance) }
            structures = (structures ?? []) + tail
        }
        if let structures { patch["structures"] = .array(structures) }
        return patch
    }

    /// The old route's edges past the rejoin, so its speed limits and tunnels stay known without a connection.
    private static func keptEdges(_ segment: TimelineSegment, request: LocalRerouteRequest, rejoinS: Double, localDistance: Double) -> [JSONValue] {
        let rejoin = rejoinS - request.segmentStart
        return (segment.raw["edgeSegments"]?.arrayValue ?? []).compactMap { value in
            guard var edge = value.objectValue, let start = edge["startDistance"]?.numberValue, let end = edge["endDistance"]?.numberValue,
                  end > rejoin else { return nil }
            edge["startDistance"] = .number(localDistance + max(0, start - rejoin))
            edge["endDistance"] = .number(localDistance + end - rejoin)
            return .object(edge)
        }
    }

    /// Each old instruction with how far along the route it stands.
    private static func place(_ old: [[String: JSONValue]], request: LocalRerouteRequest) -> [(instruction: [String: JSONValue], s: Double)] {
        var from = request.route.segments.first { $0.endDistance >= request.toS }?.startDistance ?? 0
        return old.compactMap { o in
            guard let at = NavInstruction(json: o)?.coordinate,
                  let match = RouteMatcher.match(request.route, at, window: (from, request.toS)) else { return nil }
            from = match.s
            return (o, match.s)
        }
    }

    private static func json(_ m: StreetRouter.Maneuver, translate: Translator) -> JSONValue {
        var fields: [String: JSONValue] = [
            "type": .string(m.type), "coordinate": point(Coordinates(lat: m.lat, lng: m.lng)),
            "distance": .number(m.distance), "duration": .number(m.duration),
        ]
        if let modifier = m.modifier { fields["modifier"] = .string(modifier) }
        if let street = m.streetName { fields["streetName"] = .string(street) }
        fields["text"] = NavInstruction(json: fields).map { .string(InstructionText.stepText($0, translate: translate)) }
        return .object(fields)
    }

    private static func point(_ c: Coordinates) -> JSONValue { .object(["lat": .number(c.lat), "lng": .number(c.lng)]) }
}
