import Foundation

/// Port of `web/src/lib/offline/streets/street-router.ts`: A* over a saved area's streets, and turn-by-turn maneuvers.
nonisolated enum StreetRouter {
    /// Metres per second; for driving, the fastest default road speed, which keeps the A* heuristic admissible.
    static func speed(_ profile: StreetGraph.Profile) -> Double {
        switch profile {
        case .walking: 1.35
        case .cycling: 4.5
        case .driving: 105 / 3.6
        }
    }

    /// Seconds to travel edge `e`; cyclists' cost factors are preferences, a driver's is the road's speed.
    static func edgeSeconds(_ graph: StreetGraph, _ e: Int, profile: StreetGraph.Profile) -> Double {
        profile == .driving ? graph.driveSeconds(e) : graph.edgeLength[e] / speed(profile)
    }
    static let minCostFactor = 0.85
    /// Pushing a bike the wrong way down a one-way street: slow, and a last resort.
    static let walkBikeFactor = 4.0
    /// Shorter stretches between two of the same street fold into it, as a jog across a junction.
    static let jogMetres = 20.0

    struct Step: Equatable, Sendable {
        var edge: Int
        var reverse: Bool
    }

    struct Path: Sendable {
        var steps: [Step]
        var distance: Double
        var duration: Double
    }

    struct Maneuver: Equatable, Sendable {
        var type: String
        var modifier: String?
        var streetName: String?
        var steps: Bool?
        var lng: Double
        var lat: Double
        var distance: Double
        var duration: Double
    }

    private static func costFactor(_ flags: Int, _ profile: StreetGraph.Profile) -> Double {
        if profile == .driving { return 1 }
        if profile == .walking {
            if flags & StreetFlags.steps != 0 { return 1.3 }
            return flags & StreetFlags.busy != 0 ? 1.05 : 1
        }
        if flags & StreetFlags.bikeLane != 0 { return minCostFactor }
        if flags & StreetFlags.carFree != 0 { return 0.9 }
        return flags & StreetFlags.busy != 0 ? 1.5 : 1
    }

    /// The web's binary heap, so ties pop in the same order.
    private struct MinHeap {
        private var keys: [Double] = []
        private var values: [Int] = []
        var isEmpty: Bool { keys.isEmpty }

        mutating func push(_ value: Int, _ key: Double) {
            var i = keys.count
            keys.append(key)
            values.append(value)
            while i > 0 {
                let parent = (i - 1) >> 1
                if keys[parent] <= key { break }
                keys[i] = keys[parent]
                values[i] = values[parent]
                i = parent
            }
            keys[i] = key
            values[i] = value
        }

        mutating func pop() -> Int {
            let top = values[0]
            let lastKey = keys.removeLast(), lastValue = values.removeLast()
            if !keys.isEmpty {
                var i = 0
                while true {
                    var child = i * 2 + 1
                    if child >= keys.count { break }
                    if child + 1 < keys.count, keys[child + 1] < keys[child] { child += 1 }
                    if keys[child] >= lastKey { break }
                    keys[i] = keys[child]
                    values[i] = values[child]
                    i = child
                }
                keys[i] = lastKey
                values[i] = lastValue
            }
            return top
        }
    }

    private static func search(_ graph: StreetGraph, from source: Int, profile: StreetGraph.Profile, target: Int? = nil,
                               maxCost: Double? = nil, walkBike: Bool = false) -> (cost: [Double], via: [Int]) {
        let nodes = graph.nodeCount
        var cost = [Double](repeating: .infinity, count: nodes)
        var via = [Int](repeating: -1, count: nodes)
        var done = [Bool](repeating: false, count: nodes)
        let speed = speed(profile)
        let factor = profile == .driving ? 1 : minCostFactor
        let heuristic: (Int) -> Double = { n in
            guard let target else { return 0 }
            return StreetGraph.approxMeters(graph.nodeLng[n], graph.nodeLat[n], graph.nodeLng[target], graph.nodeLat[target]) * factor / speed
        }
        var heap = MinHeap()
        cost[source] = 0
        heap.push(source, heuristic(source))
        while !heap.isEmpty {
            let n = heap.pop()
            if done[n] { continue }
            done[n] = true
            if n == target { break }
            for i in graph.adjStart[n]..<graph.adjStart[n + 1] {
                let e = graph.adjEdge[i], reverse = graph.adjReverse[i]
                guard graph.canTraverse(e, reverse: reverse, profile: profile, walkBike: walkBike) else { continue }
                let next = reverse ? graph.edgeFrom[e] : graph.edgeTo[e]
                let pushed = walkBike && graph.againstOneWay(e, reverse: reverse) ? walkBikeFactor : 1
                let c = cost[n] + edgeSeconds(graph, e, profile: profile) * costFactor(graph.edgeFlags[e], profile) * pushed
                if c >= cost[next] { continue }
                if let maxCost, c > maxCost { continue }
                cost[next] = c
                via[next] = i
                heap.push(next, c + heuristic(next))
            }
        }
        return (cost, via)
    }

    private static func path(_ graph: StreetGraph, via: [Int], from source: Int, to target: Int, profile: StreetGraph.Profile) -> Path {
        var steps: [Step] = []
        var n = target
        while n != source {
            let half = via[n], edge = graph.adjEdge[half], reverse = graph.adjReverse[half]
            steps.append(Step(edge: edge, reverse: reverse))
            n = reverse ? graph.edgeTo[edge] : graph.edgeFrom[edge]
        }
        steps.reverse()
        return path(graph, steps, profile: profile)
    }

    static func path(_ graph: StreetGraph, _ steps: [Step], profile: StreetGraph.Profile) -> Path {
        Path(steps: steps, distance: steps.reduce(0) { $0 + graph.edgeLength[$1.edge] },
             duration: steps.reduce(0) { $0 + edgeSeconds(graph, $1.edge, profile: profile) })
    }

    static func shortestPath(_ graph: StreetGraph, from source: Int, to target: Int, profile: StreetGraph.Profile) -> Path? {
        if source == target { return Path(steps: [], distance: 0, duration: 0) }
        var result = search(graph, from: source, profile: profile, target: target)
        if result.via[target] < 0, profile == .cycling { result = search(graph, from: source, profile: profile, target: target, walkBike: true) }
        guard result.via[target] >= 0 else { return nil }
        return path(graph, via: result.via, from: source, to: target, profile: profile)
    }

    /// Travel time in seconds from `source` to every node reachable within `maxSeconds`.
    static func travelTimes(_ graph: StreetGraph, from source: Int, profile: StreetGraph.Profile, maxSeconds: Double) -> [Int: Double] {
        let cost = search(graph, from: source, profile: profile, maxCost: maxSeconds).cost
        var times: [Int: Double] = [:]
        for (n, c) in cost.enumerated() where c <= maxSeconds { times[n] = c }
        return times
    }

    static func points(_ graph: StreetGraph, _ steps: [Step]) -> [[Double]] {
        var points: [[Double]] = []
        for step in steps {
            let edge = graph.edgePoints(step.edge, reverse: step.reverse)
            points.append(contentsOf: points.isEmpty ? edge : Array(edge.dropFirst()))
        }
        return points
    }

    static func bearing(_ a: [Double], _ b: [Double]) -> Double {
        let rad = Double.pi / 180
        let y = sin((b[0] - a[0]) * rad) * cos(b[1] * rad)
        let x = cos(a[1] * rad) * sin(b[1] * rad) - sin(a[1] * rad) * cos(b[1] * rad) * cos((b[0] - a[0]) * rad)
        return (atan2(y, x) / rad + 360).truncatingRemainder(dividingBy: 360)
    }

    static func turnModifier(from: Double, to: Double) -> String {
        let turn = (to - from + 540).truncatingRemainder(dividingBy: 360) - 180
        let a = abs(turn), side = turn < 0 ? "left" : "right"
        if a < 20 { return "straight" }
        if a < 60 { return "slight-\(side)" }
        if a < 135 { return side }
        if a < 170 { return "sharp-\(side)" }
        return "u-turn"
    }

    /// One maneuver wherever the street name changes.
    static func maneuvers(_ graph: StreetGraph, _ path: Path, profile: StreetGraph.Profile) -> [Maneuver] {
        guard !path.steps.isEmpty else { return [] }
        struct Run {
            var steps: [Step]
            var name: Int
            var distance: Double
            var stairs: Bool
            var seconds = 0.0
        }
        let isSteps = { (s: Step) in graph.edgeFlags[s.edge] & StreetFlags.steps != 0 }
        var runs: [Run] = []
        for step in path.steps {
            let name = graph.edgeName[step.edge]
            if let last = runs.last, last.name == name, last.stairs == isSteps(step) {
                runs[runs.count - 1].steps.append(step)
                runs[runs.count - 1].distance += graph.edgeLength[step.edge]
            } else {
                runs.append(Run(steps: [step], name: name, distance: graph.edgeLength[step.edge], stairs: isSteps(step)))
            }
            runs[runs.count - 1].seconds += edgeSeconds(graph, step.edge, profile: profile)
        }
        var i = 1
        while i < runs.count - 1 {
            let prev = runs[i - 1], run = runs[i], next = runs[i + 1]
            if run.distance < jogMetres, prev.name == next.name, prev.name >= 0, !run.stairs {
                runs[i - 1].steps += run.steps + next.steps
                runs[i - 1].distance += run.distance + next.distance
                runs[i - 1].seconds += run.seconds + next.seconds
                runs.removeSubrange(i...i + 1)
            } else {
                i += 1
            }
        }
        i = 0
        while i < runs.count - 1 {
            if runs[i].distance >= jogMetres || runs[i].stairs { i += 1; continue }
            runs[i + 1].steps.insert(contentsOf: runs[i].steps, at: 0)
            runs[i + 1].distance += runs[i].distance
            runs[i + 1].seconds += runs[i].seconds
            runs.remove(at: i)
        }
        var out: [Maneuver] = []
        var previousEnd: [[Double]]?
        for run in runs {
            let points = points(graph, run.steps)
            let modifier = previousEnd.map { turnModifier(from: bearing($0[0], $0[1]), to: bearing(points[0], points[1])) }
            out.append(Maneuver(type: previousEnd == nil ? "start" : modifier == "straight" ? "continue" : "turn", modifier: modifier,
                                streetName: run.name >= 0 ? graph.names[run.name] : nil, steps: run.stairs ? true : nil,
                                lng: points[0][0], lat: points[0][1], distance: run.distance, duration: run.seconds))
            previousEnd = Array(points.suffix(2))
        }
        let end = points(graph, path.steps).last!
        out.append(Maneuver(type: "destination", lng: end[0], lat: end[1], distance: 0, duration: 0))
        return out
    }
}
