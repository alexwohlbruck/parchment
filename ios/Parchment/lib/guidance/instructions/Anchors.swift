import Foundation
import ParchmentKit

/// The web's `lib/guidance/instructions/anchors.ts`: the landmark to hang a maneuver on, a light, a sign, a bridge seen
/// just before it. Never one that could be mistaken for another nearby.
nonisolated enum Anchors {
    /// A light this far before the turn, or this far past its node, is the turn's own.
    private static let atBeforeMeters = 25.0
    private static let atPastMeters = 10.0
    /// Two lights this close read as one: neither can be named alone.
    private static let clusterMeters = 50.0
    private static let maxOrdinal = 3
    /// Too close to the traveller to count: they may be stopped at it.
    private static let nearMeters = 8.0
    /// How far before the turn an "after" landmark may be, in seconds of travel, within bounds.
    private static let afterSec = 8.0
    private static let afterWalking = (min: 15.0, max: 40.0)
    private static let afterDriving = (min: 60.0, max: 150.0)
    private static let minStretchMeters = 15.0
    /// "Go past this intersection": one just ahead of the traveller, the turn some way beyond.
    private static let pastReachMeters = 100.0
    private static let pastClearanceMeters = 40.0
    private static let pastTurnWithinMeters = 200.0

    private static let salience: [AnchorKind: Double] = [
        .trafficSignals: 3, .stop: 3, .tunnel: 2.5, .giveWay: 2, .railCrossing: 2, .bridge: 2, .overpass: 2, .intersection: 1,
    ]
    private static let relationWeight: [Anchor.Relation: Double] = [.at: 2, .before: 2, .after: 1, .past: 0.5]
    private static let controls: Set<String> = ["traffic_signals", "stop", "give_way"]
    private static let walkingTurns: Set<ManeuverKind> = [.left, .right, .sharpLeft, .sharpRight]

    private static func score(_ anchor: Anchor, _ turn: Double) -> Double {
        salience[anchor.kind, default: 0] + relationWeight[anchor.relation, default: 0] - abs(turn - anchor.s) / 100
    }

    private static func afterWindow(_ mode: String, _ speed: Double) -> Double {
        let bounds = mode == "walking" ? afterWalking : afterDriving
        return min(bounds.max, max(bounds.min, speed * afterSec))
    }

    private static func isolated(_ points: [Double], _ s: Double) -> Bool {
        !points.contains { $0 != s && abs($0 - s) < clusterMeters }
    }

    /// A light the turn is at, counted from the traveller, or the light just before it.
    private static func lightAnchor(_ lights: [Double], from: Double, turn: Double, reach: Double) -> Anchor? {
        let ahead = lights.filter { $0 > from + nearMeters && $0 <= turn + atPastMeters }
        guard let last = ahead.last, isolated(lights, last) else { return nil }
        let countable = ahead.allSatisfy { isolated(lights, $0) } && ahead.count <= maxOrdinal
        if last >= turn - atBeforeMeters {
            return countable ? Anchor(kind: .trafficSignals, relation: .at, ordinal: ahead.count, s: last) : nil
        }
        guard turn - last <= reach, countable else { return nil }
        return Anchor(kind: .trafficSignals, relation: .after, ordinal: ahead.count, s: last)
    }

    private static func pointAnchor(_ kind: AnchorKind, _ points: [Double], from: Double, turn: Double, reach: Double) -> Anchor? {
        let ahead = points.filter { $0 > from + nearMeters && $0 <= turn + atPastMeters }
        guard let last = ahead.last, isolated(points, last) else { return nil }
        if last >= turn - atBeforeMeters { return kind == .railCrossing ? nil : Anchor(kind: kind, relation: .at, s: last) }
        // "After the stop sign" means the next one; with others before it, it names the wrong one.
        return turn - last <= reach && ahead.count == 1 ? Anchor(kind: kind, relation: .after, s: last) : nil
    }

    /// Bridges and tunnels that end just before the turn.
    private static func stretchAnchors(_ route: NavRoute, from: Double, turn: Double, reach: Double) -> [Anchor] {
        var anchors: [Anchor] = []
        var run: (kind: AnchorKind, start: Double, end: Double)?
        func close() {
            if let r = run, r.end - r.start >= minStretchMeters, r.end > from, r.end <= turn - 5, turn - r.end <= reach {
                anchors.append(Anchor(kind: r.kind, relation: .after, s: r.end))
            }
            run = nil
        }
        for edge in route.edges {
            if edge.startDistance > turn { break }
            let kind: AnchorKind? = edge.roadEnvironment == "bridge" ? .bridge : edge.roadEnvironment == "tunnel" ? .tunnel : nil
            if let r = run, kind != r.kind || edge.startDistance - r.end > 1 { close() }
            guard let kind else { continue }
            if run != nil { run?.end = edge.endDistance } else { run = (kind, edge.startDistance, edge.endDistance) }
        }
        close()
        return anchors
    }

    /// Where the route comes out from under each overpass.
    private static func overpassEnds(_ route: NavRoute, until: Double) -> [Double] {
        var ends: [Double] = []
        var open = false
        for edge in route.edges {
            if edge.startDistance > until { break }
            if edge.overpass?.isEmpty == false {
                if open, let last = ends.last, edge.startDistance - last <= 1 { ends[ends.count - 1] = edge.endDistance } else { ends.append(edge.endDistance) }
                open = true
            } else {
                open = false
            }
        }
        return ends
    }

    /// The overpass just passed before the turn, when it's the only one between the traveller and the turn.
    private static func overpassAnchor(_ route: NavRoute, from: Double, turn: Double, reach: Double) -> Anchor? {
        let ahead = overpassEnds(route, until: turn + atPastMeters).filter { $0 > from + nearMeters }
        guard ahead.count == 1, let end = ahead.first, end <= turn - 5, turn - end <= reach else { return nil }
        return Anchor(kind: .overpass, relation: .after, s: end)
    }

    /// The controlled intersection just ahead of the traveller, when the turn is beyond it.
    private static func pastAnchor(_ controls: [Double], from: Double, turn: Double) -> Anchor? {
        guard let next = controls.first(where: { $0 > from + nearMeters }),
              next - from <= pastReachMeters, turn - next <= pastTurnWithinMeters,
              next <= turn - atBeforeMeters - pastClearanceMeters else { return nil }
        let beyond = controls.contains { $0 > next + clusterMeters && $0 < turn - atBeforeMeters }
        return beyond ? nil : Anchor(kind: .intersection, relation: .past, s: next)
    }

    /// On foot, a turn at a signalled corner says which side of the light: crossing the street ahead first, or not.
    private static func cornerLight(_ step: NavStep, _ light: Anchor?) -> Anchor? {
        // A street crossed after turning already says the order.
        guard walkingTurns.contains(step.instruction.kind), step.crossing?.first != false else { return nil }
        let atLight: Anchor.Relation? = light?.relation == .at ? (step.crossing?.first == true ? .after : .before) : nil
        guard let side = step.lightSide.map({ $0 == .after ? Anchor.Relation.after : .before }) ?? atLight else { return nil }
        return Anchor(kind: .trafficSignals, relation: side, corner: true, s: light?.s ?? step.startDistance)
    }

    /// The most salient unambiguous landmark for `step`, seen from route distance `from`.
    static func landmark(_ route: NavRoute, _ step: NavStep, from: Double, speed: Double, mode: String) -> Anchor? {
        let turn = step.startDistance
        let reach = afterWindow(mode, speed)
        func positions(_ kind: String) -> [Double] {
            route.hazards.filter { $0.kind == kind && $0.startDistance <= turn + clusterMeters }.map(\.startDistance)
        }
        let walking = mode == "walking"

        // A walker passes a light at every corner, so only the one they turn at.
        let light = lightAnchor(positions("traffic_signals"), from: from, turn: turn, reach: reach)
        var candidates: [Anchor?] = [
            walking ? cornerLight(step, light) : light,
            walking ? nil : pointAnchor(.stop, positions("stop"), from: from, turn: turn, reach: reach),
            walking ? nil : pointAnchor(.giveWay, positions("give_way"), from: from, turn: turn, reach: reach),
            pointAnchor(.railCrossing, positions("rail_crossing"), from: from, turn: turn, reach: reach),
        ]
        candidates += stretchAnchors(route, from: from, turn: turn, reach: reach)
        candidates.append(overpassAnchor(route, from: from, turn: turn, reach: reach))
        if !walking {
            candidates.append(pastAnchor(route.hazards.filter { controls.contains($0.kind) }.map(\.startDistance), from: from, turn: turn))
        }
        return candidates.compactMap { $0 }.reduce(nil as Anchor?) { best, a in
            guard let best else { return a }
            return score(a, turn) > score(best, turn) ? a : best
        }
    }
}
