import Foundation
import ParchmentKit

/// The web's `lib/guidance/instructions/dismount.ts`: where a rider has to get off and push, and for how far, from the
/// edges the router marks get-off-bike.
nonisolated enum Dismounts {
    private static let cycling: Set<String> = ["cycling", "biking"]
    private static let crosswalks: Set<String> = ["marked", "unmarked", "traffic_signals", "uncontrolled"]

    private static func place(_ edge: NavEdge) -> DismountPlace {
        if edge.roadClass == "steps" { return .stairs }
        if edge.roadClass == "pedestrian" { return .plaza }
        if edge.roadEnvironment == "bridge" { return .bridge }
        if crosswalks.contains(edge.crossing?.lowercased() ?? "") { return .crosswalk }
        if edge.inPark == true { return .park }
        return edge.streetName?.isEmpty == false ? .sidewalk : .path
    }

    /// The push that starts within [from, to]: up the stairs if it has any, else through whatever most of it is.
    static func at(_ route: NavRoute, from: Double, to: Double) -> Dismount? {
        let edges = route.edges
        guard let i = edges.firstIndex(where: { $0.getOffBike == true && $0.startDistance >= from && $0.startDistance <= to }),
              cycling.contains(route.segments.indices.contains(edges[i].segmentIndex) ? route.segments[edges[i].segmentIndex].mode : "")
        else { return nil }
        let (first, last) = VerticalClimb.runAround(edges, i) { $0.getOffBike == true }
        guard first >= i else { return nil }
        let run = edges[first...last]
        let start = edges[first].startDistance, end = edges[last].endDistance
        let meters = end - start
        var lengths: [(place: DismountPlace, meters: Double)] = []
        for e in run {
            let p = place(e)
            if let k = lengths.firstIndex(where: { $0.place == p }) { lengths[k].meters += e.endDistance - e.startDistance } else {
                lengths.append((p, e.endDistance - e.startDistance))
            }
        }
        if lengths.contains(where: { $0.place == .stairs }) {
            return Dismount(place: .stairs, meters: meters, direction: VerticalClimb.at(route.walkLine, from: start, to: end)?.floor.direction)
        }
        guard meters >= Hazards.minDismountMeters, let most = lengths.reduce(nil as (place: DismountPlace, meters: Double)?, { a, b in
            guard let a else { return b }
            return b.meters > a.meters ? b : a
        }) else { return nil }
        return Dismount(place: most.place, meters: meters)
    }
}

nonisolated extension NavRoute {
    /// The route as the step passes read it, for the climbs along it.
    var walkLine: WalkLine { WalkLine(line: line, edges: edges, segments: segments) }
}
