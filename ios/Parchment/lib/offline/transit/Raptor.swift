import Foundation

/// Port of `web/src/lib/offline/transit/raptor.ts`: earliest-arrival journeys over a saved timetable, at most one per
/// number of rides, each strictly faster than the one with fewer rides.
nonisolated enum Raptor {
    /// Seconds to be at the stop before a departure, after walking to it.
    static let boardSlack = 60
    static let maxRounds = 5

    enum Leg: Sendable {
        case access(stop: Int, seconds: Double, depart: Double, arrive: Double)
        case ride(pattern: Int, run: Timetable.Run, from: Int, to: Int, depart: Double, arrive: Double)
        case transfer(from: Int, to: Int, seconds: Double, depart: Double, arrive: Double)
        case egress(stop: Int, seconds: Double, depart: Double, arrive: Double)

        var depart: Double {
            switch self {
            case .access(_, _, let d, _), .ride(_, _, _, _, let d, _), .transfer(_, _, _, let d, _), .egress(_, _, let d, _): d
            }
        }

        var arrive: Double {
            switch self {
            case .access(_, _, _, let a), .ride(_, _, _, _, _, let a), .transfer(_, _, _, _, let a), .egress(_, _, _, let a): a
            }
        }

        var isRide: Bool { if case .ride = self { true } else { false } }
    }

    struct Journey: Sendable {
        var legs: [Leg]
        var depart: Double
        var arrive: Double
        var rides: Int

        var firstRide: Leg? { legs.first(where: \.isRide) }
    }

    private enum Kind { case access, ride, transfer }

    private struct Label {
        var kind: Kind
        var stop: Int
        var arrive: Double
        var prev: Int
        var pattern = 0
        var run = Timetable.Run(trip: 0, base: 0)
        var from = 0
        var to = 0
        var seconds = 0.0
    }

    struct Query {
        /// Seconds of walking from the origin to each stop it can reach.
        var access: [(stop: Int, seconds: Double)]
        /// Seconds of walking from each stop to the destination.
        var egress: [(stop: Int, seconds: Double)]
        /// Epoch seconds.
        var departAfter: Double
    }

    private static let never = Double.infinity

    static func plan(_ tt: Timetable, _ query: Query) -> [Journey] {
        let stopCount = tt.stops.count
        var labels: [Label] = []
        var best = [Double](repeating: never, count: stopCount)
        var bestLabel = [Int](repeating: -1, count: stopCount)
        var bestEver = [Double](repeating: never, count: stopCount)
        var marked: [Int] = []
        var markedSet = Set<Int>()
        func mark(_ stop: Int) { if markedSet.insert(stop).inserted { marked.append(stop) } }

        for (stop, seconds) in query.access {
            let arrive = query.departAfter + seconds
            if arrive >= best[stop] { continue }
            best[stop] = arrive
            bestEver[stop] = arrive
            labels.append(Label(kind: .access, stop: stop, arrive: arrive, prev: -1, seconds: seconds))
            bestLabel[stop] = labels.count - 1
            mark(stop)
        }
        var runCache: [Int: [Timetable.Run]] = [:]
        func runs(_ pattern: Int) -> [Timetable.Run] {
            if let list = runCache[pattern] { return list }
            let list = tt.runsAround(pattern, epoch: Int(query.departAfter.rounded(.down)))
            runCache[pattern] = list
            return list
        }
        let egress = query.egress
        func destinationBound() -> Double {
            egress.reduce(never) { min($0, bestEver[$1.stop] + $1.seconds) }
        }

        var journeys: [Journey] = []
        var round = 1
        while round <= maxRounds, !marked.isEmpty {
            let previous = best, previousLabel = bestLabel
            var queue: [(pattern: Int, position: Int)] = []
            var queued: [Int: Int] = [:]
            for stop in marked {
                for (pattern, position) in tt.stopPatterns[stop] {
                    if let index = queued[pattern] {
                        if position < queue[index].position { queue[index].position = position }
                    } else {
                        queued[pattern] = queue.count
                        queue.append((pattern, position))
                    }
                }
            }
            var improved: [Int] = []
            var improvedSet = Set<Int>()
            let bound = destinationBound()
            for (pattern, start) in queue {
                let stops = tt.patternStops[pattern]
                let list = runs(pattern)
                var run: Timetable.Run?
                var boardPosition = -1, boardLabel = -1
                for position in start..<stops.count {
                    let stop = stops[position]
                    if let run {
                        let arrive = Double(tt.arrival(run, position))
                        if arrive < bestEver[stop], arrive < bound {
                            best[stop] = arrive
                            bestEver[stop] = arrive
                            labels.append(Label(kind: .ride, stop: stop, arrive: arrive, prev: boardLabel, pattern: pattern, run: run,
                                                from: boardPosition, to: position))
                            bestLabel[stop] = labels.count - 1
                            if improvedSet.insert(stop).inserted { improved.append(stop) }
                        }
                    }
                    let ready = previous[stop]
                    if ready == never { continue }
                    let earliest = ready + (labels[previousLabel[stop]].kind == .access ? Double(boardSlack) : 0)
                    if let run, Double(tt.departure(run, position)) <= earliest { continue }
                    if let next = list.first(where: { Double(tt.departure($0, position)) >= earliest }),
                       run == nil || tt.departure(next, position) < tt.departure(run!, position) {
                        run = next
                        boardPosition = position
                        boardLabel = previousLabel[stop]
                    }
                }
            }
            marked = improved
            markedSet = improvedSet
            for stop in improved {
                for (to, seconds) in tt.transfers[stop] {
                    let arrive = best[stop] + Double(seconds)
                    if arrive >= bestEver[to] { continue }
                    best[to] = arrive
                    bestEver[to] = arrive
                    labels.append(Label(kind: .transfer, stop: to, arrive: arrive, prev: bestLabel[stop], seconds: Double(seconds)))
                    bestLabel[to] = labels.count - 1
                    mark(to)
                }
            }
            var arrival = never, exit = -1, exitSeconds = 0.0
            for (stop, seconds) in egress {
                let label = bestLabel[stop]
                if label < 0 || labels[label].kind == .access { continue }
                if best[stop] + seconds < arrival {
                    arrival = best[stop] + seconds
                    exit = stop
                    exitSeconds = seconds
                }
            }
            if exit >= 0, arrival < (journeys.last?.arrive ?? never) {
                journeys.append(reconstruct(tt, labels, last: bestLabel[exit], exit: exit, egressSeconds: exitSeconds, departAfter: query.departAfter))
            }
            round += 1
        }
        return journeys
    }

    private static func reconstruct(_ tt: Timetable, _ labels: [Label], last: Int, exit: Int, egressSeconds: Double, departAfter: Double) -> Journey {
        var chain: [Label] = []
        var i = last
        while i >= 0 {
            chain.insert(labels[i], at: 0)
            i = labels[i].prev
        }
        var legs: [Leg] = []
        var rides = 0
        for label in chain {
            switch label.kind {
            case .access:
                legs.append(.access(stop: label.stop, seconds: label.seconds, depart: departAfter, arrive: label.arrive))
            case .ride:
                rides += 1
                legs.append(.ride(pattern: label.pattern, run: label.run, from: label.from, to: label.to,
                                  depart: Double(tt.departure(label.run, label.from)), arrive: label.arrive))
            case .transfer:
                var fromStop = label.stop
                if case .ride(let pattern, _, _, let to, _, _)? = legs.last { fromStop = tt.patternStops[pattern][to] }
                legs.append(.transfer(from: fromStop, to: label.stop, seconds: label.seconds, depart: label.arrive - label.seconds, arrive: label.arrive))
            }
        }
        let lastArrive = chain.last!.arrive
        let arrive = lastArrive + egressSeconds
        legs.append(.egress(stop: exit, seconds: egressSeconds, depart: lastArrive, arrive: arrive))
        if let firstRide = legs.first(where: \.isRide), case .access(let stop, let seconds, _, _) = legs[0] {
            let accessArrive = firstRide.depart - Double(boardSlack)
            legs[0] = .access(stop: stop, seconds: seconds, depart: accessArrive - seconds, arrive: accessArrive)
        }
        return Journey(legs: legs, depart: legs[0].depart, arrive: arrive, rides: rides)
    }
}
