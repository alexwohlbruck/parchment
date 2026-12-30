import Foundation

// The web's `lib/guidance/station-steps.ts`: steps the router doesn't make, into a station and out of it by an
// entrance, and the escalators, elevators and indoor stairs on the way.

public nonisolated enum StationSteps {
    /// A step this soon after the point still reaches it.
    private static let coverAfterMeters = 1.0

    private struct Added {
        var s: Double
        var segmentIndex: Int
        var type: String
        var station: StationVisit?
    }

    private static func visits(_ line: WalkLine) -> [Added] {
        var added: [Added] = []
        for segment in line.segments where segment.mode == "walking" {
            let entrances = line.edges.filter { $0.segmentIndex == segment.index && $0.entrance != nil }
            let exit = line.segment(segment.index - 1)?.mode == "transit" ? entrances.first : nil
            let enter = line.segment(segment.index + 1)?.mode == "transit" ? entrances.last : nil
            let visit = { (edge: NavEdge, isExit: Bool) in
                StationVisit(name: edge.entrance?.name ?? segment.entranceCorner, ref: edge.entrance?.ref, exit: isExit)
            }
            if let exit { added.append(Added(s: exit.startDistance, segmentIndex: segment.index, type: "exitStation", station: visit(exit, true))) }
            if let enter, enter != exit {
                added.append(Added(s: enter.startDistance, segmentIndex: segment.index, type: "enterStation", station: visit(enter, false)))
            }
        }
        return added
    }

    /// Escalators, elevators and indoor stairs, which a walker goes straight onto without a turn.
    private static func climbs(_ line: WalkLine) -> [Added] {
        var added: [Added] = []
        for (i, edge) in line.edges.enumerated() {
            guard let via = VerticalClimb.via(edge), line.segment(edge.segmentIndex)?.mode == "walking" else { continue }
            if i > 0, VerticalClimb.via(line.edges[i - 1]) == via, edge.startDistance - line.edges[i - 1].endDistance <= 1 { continue }
            if let run = VerticalClimb.at(line, from: edge.startDistance - 1, to: edge.startDistance), via != .stairs || run.indoor {
                added.append(Added(s: edge.startDistance, segmentIndex: edge.segmentIndex, type: via.rawValue))
            }
        }
        return added
    }

    public static func apply(_ steps: [NavStep], _ line: WalkLine) -> [NavStep] {
        var out = steps
        for add in visits(line) + climbs(line) {
            let covering = out.firstIndex {
                $0.segmentIndex == add.segmentIndex && $0.startDistance >= add.s - VerticalClimb.lookaheadMeters && $0.startDistance <= add.s + coverAfterMeters
            }
            if let covering {
                if let station = add.station { out[covering].station = station }
                continue
            }
            out.append(NavStep(
                index: -1, segmentIndex: add.segmentIndex, startDistance: add.s,
                instruction: NavInstruction(type: add.type, coordinate: line.at(add.s)),
                station: add.station
            ))
        }
        return out.enumerated()
            .sorted {
                let (a, b) = ($0.element, $1.element)
                if a.startDistance != b.startDistance { return a.startDistance < b.startDistance }
                if a.segmentIndex != b.segmentIndex { return a.segmentIndex < b.segmentIndex }
                return $0.offset < $1.offset
            }
            .enumerated()
            .map { index, item in
                var step = item.element
                step.index = index
                return step
            }
    }
}
