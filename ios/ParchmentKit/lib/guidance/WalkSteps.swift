import Foundation

// The web's `lib/guidance/walk-steps.ts`. On foot, GraphHopper turns at every kink of a sidewalk and crosswalk; steps
// that close together are one maneuver, read from the headings either side, with the street crossed as a detail of it.

public nonisolated enum Passage: String, Equatable, Sendable {
    case building, arcade, indoor, underpass
}

/// A crossing, joined across islands.
public nonisolated struct Crossed: Equatable, Sendable {
    public var start: Double
    public var end: Double
    public var edge: NavEdge
    public var edges: [NavEdge]
    public var names: [String]
}

public nonisolated enum WalkSteps {
    /// Steps this close after the last one, or after the crossing it starts, belong to it.
    private static let jogMeters = 20.0
    private static let maxSpanMeters = 70.0
    private static let chordMeters = 25.0
    private static let minChordMeters = 4.0
    private static let straightDeg = 35.0
    private static let slightDeg = 60.0
    private static let sharpDeg = 140.0
    private static let uturnDeg = 170.0
    /// Just past the maneuver, where stairs or a footbridge would start.
    private static let pastMeters = 8.0
    private static let maxCrossingMeters = 45.0
    /// Two crossings this close, from one corner to the next, are a diagonal across the junction.
    private static let diagonalGapMeters = 25.0

    public static let paths: Set<String> = ["footway", "path", "pedestrian", "cycleway"]
    private static let crossings: Set<String> = ["marked", "unmarked", "traffic_signals", "uncontrolled"]
    private static let fixed: Set<ManeuverKind> = [.arrive, .board, .roundabout]
    private static let forks: Set<ManeuverKind> = [.keepLeft, .keepRight]
    private static let cornerTurns: Set<ManeuverKind> = [.left, .right, .sharpLeft, .sharpRight]

    /// A path tagged as crossing something nameless and unsignalled is most likely passing a driveway.
    private static func isCrossing(_ e: NavEdge) -> Bool {
        guard paths.contains(e.roadClass ?? ""), let crossing = e.crossing?.lowercased(), Self.crossings.contains(crossing) else { return false }
        return e.crossingName?.isEmpty == false || crossing == "traffic_signals"
    }

    private static func turnKind(_ delta: Double) -> ManeuverKind {
        let left = delta < 0
        let angle = abs(delta)
        if angle < straightDeg { return .straight }
        if angle >= uturnDeg { return .uturn }
        if angle < slightDeg { return left ? .slightLeft : .slightRight }
        if angle >= sharpDeg { return left ? .sharpLeft : .sharpRight }
        return left ? .left : .right
    }

    private static func roadName(_ instruction: NavInstruction) -> String {
        instruction.streetName?.nilIfEmpty ?? instruction.streetRef?.nilIfEmpty ?? ""
    }

    /// The crossings, each joined across islands, that start within `[from, to]`.
    public static func crossingsWithin(_ edges: [NavEdge], from: Double, to: Double) -> [Crossed] {
        var found: [Crossed] = []
        var k = 0
        while k < edges.count && edges[k].startDistance <= to {
            defer { k += 1 }
            if edges[k].startDistance < from || !isCrossing(edges[k]) { continue }
            var end = edges[k].endDistance
            var i = k + 1
            while i < edges.count && edges[i].startDistance - end <= 1 && isCrossing(edges[i]) {
                end = edges[i].endDistance
                i += 1
            }
            let parts = Array(edges[k..<i])
            var names: [String] = []
            for name in parts.compactMap(\.crossingName) where !names.contains(name) { names.append(name) }
            // A sidewalk carries the tag of a crossing node along it; a crosswalk is short.
            if end - edges[k].startDistance <= maxCrossingMeters {
                found.append(Crossed(start: edges[k].startDistance, end: end, edge: edges[k], edges: parts, names: names))
            }
            k = i - 1
        }
        return found
    }

    /// "Eastern Parkway" and its service road are one street to cross.
    public static func sameStreet(_ a: String, _ b: String) -> Bool { a.hasPrefix(b) || b.hasPrefix(a) }

    private static func signalled(_ c: Crossed) -> Bool { c.edge.crossing?.lowercased() == "traffic_signals" }

    /// The other street crossed at a diagonal corner, just before or after `crossed`, starting within `(from, to)`.
    private static func diagonalPartner(_ edges: [NavEdge], _ crossed: Crossed, _ road: String, from: Double, to: Double) -> (name: String, before: Bool)? {
        let near = crossingsWithin(edges, from: max(from, crossed.start - diagonalGapMeters - maxCrossingMeters),
                                   to: min(to, crossed.end + diagonalGapMeters))
        for c in near {
            guard let name = c.names.first, c.start != crossed.start, !name.isEmpty, !sameStreet(name, road) else { continue }
            let before = c.start < crossed.start
            if (before ? crossed.start - c.end : c.start - crossed.end) <= diagonalGapMeters { return (name, before) }
        }
        return nil
    }

    private static func heading(_ line: WalkLine, _ from: Double, _ to: Double) -> Double {
        Geodesy.bearingDeg(line.at(from), line.at(max(to, from + minChordMeters)))
    }

    /// The passage, arcade, building or underpass walked into from `before` onto `past`.
    public static func passageInto(_ before: NavEdge?, _ past: NavEdge?) -> Passage? {
        if let passage = past?.passage { return passage == before?.passage ? nil : passage }
        let tunnel = { (e: NavEdge?) in e?.roadEnvironment == "tunnel" && paths.contains(e?.roadClass ?? "") }
        return tunnel(past) && !tunnel(before) ? .underpass : nil
    }

    /// Stairs, a footbridge, a passage or a park gate just past `s`: a step there says so, even going straight.
    private static func marksPath(_ line: WalkLine, _ s: Double) -> Bool {
        let past = line.edges.first { $0.startDistance <= s + pastMeters && $0.endDistance >= s + pastMeters }
        let before = line.edges.first { $0.startDistance <= s - pastMeters && $0.endDistance >= s - pastMeters }
        guard let past else { return false }
        return past.roadClass == "steps"
            || (past.roadEnvironment == "bridge" && paths.contains(past.roadClass ?? ""))
            || (past.inPark == true && before?.inPark != true)
            || passageInto(before, past) != nil
    }

    /// Walking steps merged into the maneuvers a walker makes. A straight crossing of a side street, or a jog along the
    /// same street, says nothing at all.
    public static func apply(_ steps: [NavStep], _ line: WalkLine) -> [NavStep] {
        var out: [NavStep] = []
        let walks = { (step: NavStep) in line.segment(step.segmentIndex)?.mode == "walking" }
        let firstOfSegment = { (k: Int) in k == 0 || steps[k - 1].segmentIndex != steps[k].segmentIndex }
        let mergeable = { (k: Int) in walks(steps[k]) && !firstOfSegment(k) && !fixed.contains(steps[k].instruction.kind) }
        let reach = { (step: NavStep) in
            crossingsWithin(line.edges, from: step.startDistance - 1, to: step.startDistance + jogMeters).first?.end ?? step.startDistance
        }

        // Where the last maneuver told ended: crossings before it are already spoken for.
        var claimed = -Double.infinity
        var i = 0
        while i < steps.count {
            if !mergeable(i) {
                claimed = steps[i].startDistance
                out.append(steps[i])
                i += 1
                continue
            }
            let start = i
            let first = steps[i]
            var j = i
            var end = max(first.startDistance, reach(first))
            while j + 1 < steps.count && mergeable(j + 1) && steps[j + 1].segmentIndex == first.segmentIndex
                    && steps[j + 1].startDistance <= end + jogMeters && steps[j + 1].startDistance - first.startDistance <= maxSpanMeters {
                j += 1
                end = max(end, reach(steps[j]))
            }
            let last = steps[j]
            guard let segment = line.segment(first.segmentIndex) else { i = j + 1; continue }
            let previous = steps[i - 1]
            let next = j + 1 < steps.count ? steps[j + 1] : nil
            let a = first.startDistance
            let before = heading(line, max(previous.startDistance, a - chordMeters, segment.startDistance), a)
            let afterEnd = min(next?.startDistance ?? segment.endDistance, end + chordMeters, segment.endDistance)
            let after = heading(line, min(end, afterEnd - minChordMeters), afterEnd)
            let kind = turnKind(Bearing.delta(before, after))

            let along = roadName(previous.instruction)
            let onto = roadName(last.instruction)
            // Doubling back: on to the crossing, over, and back the way they came on the other side.
            let back = kind == .uturn
            let crossings = crossingsWithin(line.edges, from: a - 1, to: end)
            // Crossing the street walked along, to its other side, is worth saying even going straight.
            let sideSwitch = kind == .straight && !along.isEmpty ? crossings.first { $0.names.contains(along) } : nil
            let crossed = sideSwitch ?? crossings.first
            let crossedFirst = kind == .straight || back
                || (crossed.map { abs(Bearing.delta(before, heading(line, $0.start, $0.end))) < straightDeg } ?? false)
            // Crossed before turning, it's the street turned onto; after, the one left behind.
            let named: String = {
                guard let crossed else { return "" }
                if sideSwitch != nil && !along.isEmpty { return along }
                if let name = crossed.edge.crossingName, !name.isEmpty { return name }
                return kind == .straight ? "" : crossedFirst ? onto : along
            }()
            // Turning onto a street takes the walker across the one left behind; across the one turned onto is a sidewalk's tag.
            let implied = crossed != nil && !crossedFirst && !onto.isEmpty && (named.isEmpty || named == along || named == onto)
            let road = !named.isEmpty && (named != onto || (crossedFirst && !back)) ? named : ""
            let partner = kind == .straight && !road.isEmpty
                ? crossed.flatMap { diagonalPartner(line.edges, $0, road, from: claimed, to: (next?.startDistance ?? .infinity) - 2) }
                : nil
            let corner: String? = (back || sideSwitch != nil) && crossed != nil && partner == nil
                ? steps[start...j].map { roadName($0.instruction) }.first { !$0.isEmpty && $0 != along && $0 != onto && $0 != named }
                : nil
            let signals = crossed.map(signalled) ?? false
            let passedUnsignalled = crossingsWithin(line.edges, from: claimed, to: a - 2).contains { !signalled($0) }
            // At an ordinary corner it's the crosswalk; the light only when it, not the corner, says which.
            let light = signals && (back || (sideSwitch != nil && partner == nil && (corner == nil || passedUnsignalled)))
            let crossing: StepCrossing? = crossed.flatMap { c in
                if implied { return nil }
                var way = StepCrossing(road: road.isEmpty ? nil : (partner?.before == true ? partner?.name : road),
                                       signals: signals, first: crossedFirst)
                if let partner { way.then = partner.before ? road : partner.name }
                way.at = corner
                way.light = light
                way.unmarked = c.edge.crossing?.lowercased() == "unmarked"
                way.island = c.edges.contains { $0.crossingIsland == true }
                way.button = c.edges.contains { $0.buttonOperated == true }
                way.diagonal = c.edges.contains { $0.crossingDiagonal == true }
                return way
            }
            let lightSide: LightSide? = signals && cornerTurns.contains(kind) ? (crossedFirst ? .after : .before) : nil
            let special = marksPath(line, a) || marksPath(line, end)
            i = j + 1
            let ghKind = last.instruction.kind
            // A lone fork between unnamed paths is a choice to make; on a street it's a sidewalk's kink.
            if start == j && forks.contains(ghKind) && onto.isEmpty {
                claimed = end
                var fork = last
                if crossing?.road != nil { fork.crossing = crossing }
                out.append(fork)
                continue
            }
            // Straight on, a new name or a side street crossed is no maneuver.
            if kind == .straight && !special && sideSwitch == nil && (!along.isEmpty || crossing == nil) { continue }
            claimed = end

            let unchanged = start == j && ghKind == kind && crossing == nil
            var merged = last
            merged.startDistance = a
            merged.instruction.type = kind == .straight ? "continue" : "turn"
            merged.instruction.modifier = kind == .uturn ? "u-turn" : kind.rawValue
            merged.instruction.coordinate = first.instruction.coordinate
            merged.instruction.distance = steps[start...j].reduce(0) { $0 + $1.instruction.distance }
            merged.instruction.text = unchanged ? last.instruction.text : ""
            if let crossing { merged.crossing = crossing }
            if let lightSide { merged.lightSide = lightSide }
            out.append(merged)
        }
        return out.enumerated().map { index, step in
            var step = step
            step.index = index
            return step
        }
    }
}
