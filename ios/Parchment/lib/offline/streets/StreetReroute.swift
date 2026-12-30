import Foundation
import ParchmentKit

/// A driver who has left `route` at `position`, heading back to it between `fromS` and `toS` or on to `destination`.
nonisolated struct LocalRerouteRequest: Sendable {
    var position: Coordinates
    var heading: Double?
    var speed: Double?
    var route: NavRoute
    var fromS: Double
    var toS: Double
    /// Planned seconds left on the route from a distance along it to `toS`.
    var secondsAfter: @Sendable (Double) -> Double
    var destination: Coordinates
    /// Where the segment being driven starts on `route`.
    var segmentStart = 0.0
}

/// A corridor route: the local drive, then the old route from `rejoinS`, or to the destination when `rejoinS` is nil.
/// When it rejoins, the last maneuver is the turn back onto the old route, without its street name.
nonisolated struct LocalReroute: Sendable {
    var points: [Coordinates]
    var maneuvers: [StreetRouter.Maneuver]
    var rejoinS: Double?
    var distance: Double
    var seconds: Double
    var structures: [JSONValue]?
}

/// 14i's corridor reroute: edge-based Dijkstra over a driving graph, so one-ways and turn restrictions hold.
nonisolated enum StreetReroute {
    static let startMetres = 60.0
    static let rejoinMetres = 15.0
    /// Sharpest turn onto the old route at a rejoin; past it the driver would be turning back.
    static let rejoinTurn = 135.0
    static let headingLimit = 60.0
    /// Edges this much farther than the nearest aren't the road the car is on.
    static let startSlack = 15.0
    static let headingSpeed = 3.0
    static let uTurnSeconds = 60.0
    static let turnSeconds = 4.0
    static let maxSeconds = 30 * 60.0
    private static let rejoinStep = 20.0
    private static let destinationMetres = 300.0

    private struct Rejoin {
        var s: Double
        var bearing: Double
        var seconds: Double
    }

    private struct Start {
        var half: Int
        var seconds: Double
        var trim: Double
        var point: [Double]
    }

    private struct Projection {
        var distance: Double
        var along: Double
        var length: Double
        var bearing: Double
        var point: [Double]
    }

    private struct Heap {
        private var keys: [Double] = []
        private var values: [Int] = []
        var isEmpty: Bool { keys.isEmpty }

        mutating func push(_ value: Int, _ key: Double) {
            keys.append(key)
            values.append(value)
            var i = keys.count - 1
            while i > 0 {
                let parent = (i - 1) >> 1
                if keys[parent] <= keys[i] { break }
                swapAt(i, parent)
                i = parent
            }
        }

        mutating func pop() -> (value: Int, key: Double) {
            let top = (values[0], keys[0])
            swapAt(0, keys.count - 1)
            keys.removeLast()
            values.removeLast()
            var i = 0
            while true {
                var child = i * 2 + 1
                if child >= keys.count { break }
                if child + 1 < keys.count, keys[child + 1] < keys[child] { child += 1 }
                if keys[child] >= keys[i] { break }
                swapAt(i, child)
                i = child
            }
            return top
        }

        private mutating func swapAt(_ a: Int, _ b: Int) {
            keys.swapAt(a, b)
            values.swapAt(a, b)
        }
    }

    static func reroute(_ graph: StreetGraph, _ request: LocalRerouteRequest) -> LocalReroute? {
        let starts = starts(graph, request)
        guard !starts.isEmpty else { return nil }
        let rejoins = rejoins(graph, request)
        let destination = graph.nearestNode(lng: request.destination.lng, lat: request.destination.lat, profile: .driving,
                                            maxMeters: destinationMetres)

        var cost = [Double](repeating: .infinity, count: graph.adjEdge.count)
        var via = [Int](repeating: -1, count: graph.adjEdge.count)
        var heap = Heap()
        var trims: [Int: Start] = [:]
        for start in starts where start.seconds < cost[start.half] {
            cost[start.half] = start.seconds
            trims[start.half] = start
            heap.push(start.half, start.seconds)
        }

        var best = -1
        var bestTotal = Double.infinity
        var bestRejoin: Rejoin?
        while !heap.isEmpty {
            let (h, c) = heap.pop()
            if c > cost[h] { continue }
            if c >= bestTotal || c > maxSeconds { break }
            let e = graph.adjEdge[h], node = graph.next(h)
            if node == destination, c < bestTotal {
                best = h
                bestTotal = c
                bestRejoin = nil
            }
            if let rejoin = usableRejoin(graph, h, rejoins) {
                let total = c + rejoin.seconds + rejoinTurnSeconds(graph, h, rejoin)
                if total < bestTotal {
                    best = h
                    bestTotal = total
                    bestRejoin = rejoin
                }
            }
            let exits = (graph.adjStart[node]..<graph.adjStart[node + 1]).filter { next in
                let e2 = graph.adjEdge[next]
                return graph.canTraverse(e2, reverse: graph.adjReverse[next], profile: .driving) && graph.turnAllowed(from: e, via: node, to: e2)
            }
            let deadEnd = exits.allSatisfy { graph.adjEdge[$0] == e }
            for next in exits {
                let e2 = graph.adjEdge[next]
                let uTurn = e2 == e
                if uTurn, !deadEnd { continue }
                let turn = uTurn ? uTurnSeconds : turnCost(graph, into: h, out: next)
                let nc = c + turn + graph.driveSeconds(e2)
                if nc >= cost[next] { continue }
                cost[next] = nc
                via[next] = h
                heap.push(next, nc)
            }
        }
        guard best >= 0 else { return nil }

        var halves: [Int] = []
        var h = best
        while h >= 0 {
            halves.append(h)
            h = via[h]
        }
        halves.reverse()
        if bestRejoin == nil, let k = halves.firstIndex(where: { usableRejoin(graph, $0, rejoins) != nil }) {
            // A drive to the destination that meets the old route on the way follows it from there.
            best = halves[k]
            bestRejoin = usableRejoin(graph, best, rejoins)
            halves.removeSubrange((k + 1)...)
        }
        guard let start = trims[halves[0]] else { return nil }
        let steps = halves.map { StreetRouter.Step(edge: graph.adjEdge[$0], reverse: graph.adjReverse[$0]) }
        let path = StreetRouter.path(graph, steps, profile: .driving)
        let first = steps[0].edge
        let trimSeconds = graph.driveSeconds(first) * start.trim / max(1, graph.edgeLength[first])

        var maneuvers = StreetRouter.maneuvers(graph, path, profile: .driving)
        maneuvers[0].lng = start.point[0]
        maneuvers[0].lat = start.point[1]
        maneuvers[0].distance = max(0, maneuvers[0].distance - start.trim)
        maneuvers[0].duration = max(0, maneuvers[0].duration - trimSeconds)
        var points = trimmed(StreetRouter.points(graph, steps), trim: start.trim, start: start.point).map { Coordinates(lat: $0[1], lng: $0[0]) }
        if let rejoin = bestRejoin {
            var end = maneuvers.removeLast()
            let modifier = StreetRouter.turnModifier(from: arrivalBearing(graph, best), to: rejoin.bearing)
            end.type = modifier == "straight" ? "continue" : "turn"
            end.modifier = modifier
            maneuvers.append(end)
            points += aheadPoints(request.route, from: rejoin.s, to: request.toS).dropFirst()
        }
        return LocalReroute(points: points, maneuvers: maneuvers, rejoinS: bestRejoin?.s, distance: path.distance - start.trim, seconds: cost[best],
                            structures: graph.pathStructures(steps, trim: start.trim))
    }

    /// Edges within reach of the position, entered in the direction of travel at the projected point.
    private static func starts(_ graph: StreetGraph, _ request: LocalRerouteRequest) -> [Start] {
        let p = request.position
        let heading = (request.speed ?? 0) > headingSpeed ? request.heading : nil
        let near = near(graph, p, startMetres)
        guard let nearest = near.values.map(\.distance).min() else { return [] }
        var out: [Start] = []
        for (e, at) in near where at.distance <= nearest + startSlack {
            for reverse in [false, true] where graph.canTraverse(e, reverse: reverse, profile: .driving) {
                let along = reverse ? at.length - at.along : at.along
                let bearing = reverse ? (at.bearing + 180).truncatingRemainder(dividingBy: 360) : at.bearing
                if let heading, abs(Bearing.delta(bearing, heading)) > headingLimit { continue }
                let left = graph.edgeLength[e] - along
                let seconds = graph.driveSeconds(e) * left / max(1, graph.edgeLength[e]) + at.distance / 10
                out.append(Start(half: graph.half(e, reverse: reverse), seconds: seconds, trim: along, point: at.point))
            }
        }
        return out
    }

    /// The drivable edges within `metres` of `p`, and where each passes it.
    private static func near(_ graph: StreetGraph, _ p: Coordinates, _ metres: Double) -> [Int: Projection] {
        var out: [Int: Projection] = [:]
        for e in graph.edgesNear(lng: p.lng, lat: p.lat, maxMeters: metres) where graph.edgeFlags[e] & StreetFlags.car != 0 {
            if let at = project(graph.edgePoints(e, reverse: false), lng: p.lng, lat: p.lat), at.distance <= metres { out[e] = at }
        }
        return out
    }

    static func reaches(_ graph: StreetGraph, _ p: Coordinates, metres: Double) -> Bool { !near(graph, p, metres).isEmpty }

    private static func project(_ points: [[Double]], lng: Double, lat: Double) -> Projection? {
        guard points.count >= 2 else { return nil }
        let cosLat = cos(lat * .pi / 180)
        var walked = 0.0
        var best = Projection(distance: .infinity, along: 0, length: 0, bearing: 0, point: points[0])
        for k in 0..<(points.count - 1) {
            let a = points[k], b = points[k + 1]
            let dx = (b[0] - a[0]) * cosLat, dy = b[1] - a[1]
            let len2 = dx * dx + dy * dy
            let t = len2 > 0 ? min(1, max(0, ((lng - a[0]) * cosLat * dx + (lat - a[1]) * dy) / len2)) : 0
            let q = [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]
            let d = StreetGraph.approxMeters(lng, lat, q[0], q[1])
            let piece = StreetGraph.approxMeters(a[0], a[1], b[0], b[1])
            if d < best.distance { best = Projection(distance: d, along: walked + piece * t, length: 0, bearing: StreetRouter.bearing(a, b), point: q) }
            walked += piece
        }
        best.length = walked
        return best
    }

    /// Graph nodes beside the route ahead, each with where it joins and what is left from there.
    private static func rejoins(_ graph: StreetGraph, _ request: LocalRerouteRequest) -> [Int: Rejoin] {
        var out: [Int: Rejoin] = [:]
        var s = request.fromS
        while s <= request.toS {
            let at = request.route.point(at: s)
            for n in graph.nodesNear(lng: at.lng, lat: at.lat, maxMeters: rejoinStep + rejoinMetres) where out[n] == nil {
                let node = Coordinates(lat: graph.nodeLat[n], lng: graph.nodeLng[n])
                let window = (from: max(request.fromS, s - 2 * rejoinStep), to: min(request.toS, s + 2 * rejoinStep))
                guard let match = RouteMatcher.match(request.route, node, window: window), match.offset <= rejoinMetres else { continue }
                out[n] = Rejoin(s: match.s, bearing: match.bearing, seconds: request.secondsAfter(match.s))
            }
            s += rejoinStep
        }
        return out
    }

    private static func usableRejoin(_ graph: StreetGraph, _ half: Int, _ rejoins: [Int: Rejoin]) -> Rejoin? {
        guard let rejoin = rejoins[graph.next(half)], abs(Bearing.delta(arrivalBearing(graph, half), rejoin.bearing)) <= rejoinTurn
        else { return nil }
        return rejoin
    }

    private static func rejoinTurnSeconds(_ graph: StreetGraph, _ half: Int, _ rejoin: Rejoin) -> Double {
        abs(Bearing.delta(arrivalBearing(graph, half), rejoin.bearing)) > 45 ? turnSeconds : 0
    }

    private static func arrivalBearing(_ graph: StreetGraph, _ half: Int) -> Double {
        let points = graph.edgePoints(graph.adjEdge[half], reverse: graph.adjReverse[half])
        return StreetRouter.bearing(points[points.count - 2], points[points.count - 1])
    }

    private static func departureBearing(_ graph: StreetGraph, _ half: Int) -> Double {
        let points = graph.edgePoints(graph.adjEdge[half], reverse: graph.adjReverse[half])
        return StreetRouter.bearing(points[0], points[1])
    }

    private static func turnCost(_ graph: StreetGraph, into: Int, out: Int) -> Double {
        abs(Bearing.delta(arrivalBearing(graph, into), departureBearing(graph, out))) > 45 ? turnSeconds : 0
    }

    /// `points` without the first `trim` metres, starting at `start`.
    private static func trimmed(_ points: [[Double]], trim: Double, start: [Double]) -> [[Double]] {
        var walked = 0.0
        for k in 0..<(points.count - 1) {
            walked += StreetGraph.approxMeters(points[k][0], points[k][1], points[k + 1][0], points[k + 1][1])
            if walked > trim { return [start] + points[(k + 1)...] }
        }
        return [start, points[points.count - 1]]
    }

    private static func aheadPoints(_ route: NavRoute, from: Double, to: Double) -> [Coordinates] {
        let inner = route.points.indices.filter { route.cumulative[$0] > from && route.cumulative[$0] < to }.map { route.points[$0] }
        return [route.point(at: from)] + inner + [route.point(at: to)]
    }
}
