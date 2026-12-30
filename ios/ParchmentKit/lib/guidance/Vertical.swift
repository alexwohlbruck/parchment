import Foundation

/// The web's `lib/guidance/vertical.ts`: which way the route climbs on stairs, escalators and elevators, read from the
/// indoor levels either side of them, else from the edges' grades.
public nonisolated enum Vertical: String, Equatable, Sendable {
    case up, down
}

public nonisolated enum VerticalVia: String, Equatable, Sendable {
    case stairs, escalator, elevator
}

/// Where a climb leaves the walker: a numbered level, or the platform or street of a station.
public nonisolated struct FloorChange: Equatable, Sendable {
    public nonisolated enum Destination: String, Equatable, Sendable {
        case platform, street
    }

    public var direction: Vertical?
    public var level: String?
    public var to: Destination?
}

public nonisolated struct VerticalRun: Equatable, Sendable {
    public var via: VerticalVia
    public var start: Double
    public var end: Double
    /// The run has indoor levels on either side.
    public var indoor: Bool
    public var floor = FloorChange()
}

public nonisolated enum VerticalClimb {
    /// Below this the elevation model can't tell up from down.
    public static let minRiseMeters = 1.0
    private static let joinedMeters = 1.0
    /// A step or two in a path isn't a flight of stairs.
    private static let minStairsMeters = 2.0
    /// How far past a step the climb it leads onto is read.
    public static let lookaheadMeters = 8.0

    public static func via(_ edge: NavEdge) -> VerticalVia? {
        if edge.elevator == true { return .elevator }
        guard edge.roadClass == "steps" else { return nil }
        return edge.conveying == true ? .escalator : .stairs
    }

    /// Metres climbed over [from, to], from the edges' average grades.
    public static func rise(_ edges: [NavEdge], from: Double, to: Double) -> Double {
        var total = 0.0
        for e in edges {
            if e.startDistance >= to { break }
            if e.endDistance <= from { continue }
            total += ((e.averageSlope ?? 0) / 100) * (min(e.endDistance, to) - max(e.startDistance, from))
        }
        return total
    }

    public static func direction(_ edges: [NavEdge], from: Double, to: Double, min minimum: Double = minRiseMeters) -> Vertical? {
        let climbed = rise(edges, from: from, to: to)
        if climbed >= minimum { return .up }
        return climbed <= -minimum ? .down : nil
    }

    /// An edge's level: nil outdoors, NaN where it spans a range like "-1;0".
    private static func level(_ edge: NavEdge?) -> Double? {
        guard let level = edge?.level?.trimmingCharacters(in: .whitespaces), !level.isEmpty else { return nil }
        return Double(level) ?? .nan
    }

    /// Indices of the contiguous edges around `i` that pass `test`.
    public static func runAround(_ edges: [NavEdge], _ i: Int, _ test: (NavEdge) -> Bool) -> (first: Int, last: Int) {
        var first = i, last = i
        while first > 0 && test(edges[first - 1]) && edges[first].startDistance - edges[first - 1].endDistance <= joinedMeters { first -= 1 }
        while last + 1 < edges.count && test(edges[last + 1]) && edges[last + 1].startDistance - edges[last].endDistance <= joinedMeters { last += 1 }
        return (first, last)
    }

    private static func entranceWithin(_ edges: [NavEdge], _ segmentIndex: Int, _ from: Double, _ to: Double) -> Bool {
        edges.contains { $0.entrance != nil && $0.segmentIndex == segmentIndex && $0.startDistance >= from && $0.startDistance <= to }
    }

    private static func climbWithin(_ edges: [NavEdge], _ from: Double, _ to: Double) -> Bool {
        edges.contains { via($0) != nil && $0.startDistance > from && $0.startDistance < to }
    }

    /// Inside a station, or changing trains, the last climb before boarding reaches the platform; the last before the exit, the street.
    private static func stationEnd(_ line: WalkLine, start: Double, end: Double, segmentIndex: Int) -> FloorChange.Destination? {
        guard line.segments.indices.contains(segmentIndex) else { return nil }
        let segment = line.segments[segmentIndex]
        guard segment.mode == "walking" else { return nil }
        let edges = line.edges
        let before = segmentIndex > 0 ? line.segments[segmentIndex - 1] : nil
        let after = segmentIndex + 1 < line.segments.count ? line.segments[segmentIndex + 1] : nil
        let inside = before?.mode == "transit" || entranceWithin(edges, segmentIndex, segment.startDistance, start)
        if after?.mode == "transit" && inside && !climbWithin(edges, end, segment.endDistance) { return .platform }
        if before?.mode == "transit",
           let exit = edges.first(where: { $0.entrance != nil && $0.segmentIndex == segmentIndex && $0.startDistance >= end - joinedMeters }),
           !entranceWithin(edges, segmentIndex, segment.startDistance, start),
           !climbWithin(edges, end, exit.startDistance) {
            return .street
        }
        return nil
    }

    /// The stairs, escalator or elevator under way within [from, to], and where it leads.
    public static func at(_ line: WalkLine, from: Double, to: Double) -> VerticalRun? {
        let edges = line.edges
        var i = 0
        while i < edges.count && edges[i].startDistance <= to {
            defer { i += 1 }
            guard let kind = via(edges[i]), edges[i].endDistance > from + joinedMeters else { continue }
            let (first, last) = runAround(edges, i) { via($0) == kind }
            if kind == .stairs && edges[last].endDistance - edges[first].startDistance < minStairsMeters {
                i = last
                continue
            }
            return climb(line, kind, first, last)
        }
        return nil
    }

    private static func climb(_ line: WalkLine, _ via: VerticalVia, _ first: Int, _ last: Int) -> VerticalRun {
        let edges = line.edges
        let start = edges[first].startDistance
        let end = edges[last].endDistance
        let below = first > 0 ? level(edges[first - 1]) : nil
        let above = last + 1 < edges.count ? level(edges[last + 1]) : nil
        var run = VerticalRun(via: via, start: start, end: end, indoor: below != nil || above != nil)
        // The street carries no level: it's the ground floor.
        let fromN = below ?? 0
        let toN = above ?? 0
        if run.indoor && fromN.isFinite && toN.isFinite && fromN != toN {
            run.floor.direction = toN > fromN ? .up : .down
            if above != nil { run.floor.level = edges[last + 1].level?.trimmingCharacters(in: .whitespaces) }
        } else {
            run.floor.direction = direction(edges, from: start, to: end)
        }
        run.floor.to = stationEnd(line, start: start, end: end, segmentIndex: edges[first].segmentIndex)
        return run
    }
}
