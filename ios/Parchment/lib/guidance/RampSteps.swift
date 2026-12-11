import Foundation
import ParchmentKit

// The web's `lib/guidance/ramp-steps.ts`. A ramp that switches back and forth, as up to a bridge, gets a hairpin step
// from the router at every corner; to a walker or rider it's one instruction.

nonisolated enum RampSteps {
    private static let hairpinDeg = 135.0
    private static let chordMeters = 12.0
    /// Router steps this close are the corners of one hairpin.
    private static let cornerMeters = 20.0
    /// Hairpins further apart than this are separate turns.
    private static let maxLegMeters = 150.0
    /// A bridge this close to the ramp is the one it serves.
    private static let bridgeReachMeters = 100.0
    private static let minRiseMeters = 2.0

    private static let rampPaths: Set<String> = ["footway", "path", "cycleway"]
    private static let onFoot: Set<String> = ["walking", "cycling", "biking"]

    private static func roadName(_ step: NavStep) -> String {
        step.instruction.streetName?.nilIfEmpty ?? step.instruction.streetRef?.nilIfEmpty ?? ""
    }

    private static func onRamp(_ line: WalkLine, _ step: NavStep) -> Bool {
        let s = step.startDistance + chordMeters / 2
        guard let edge = line.edges.first(where: { $0.startDistance <= s && $0.endDistance >= s }) else { return false }
        return rampPaths.contains(edge.roadClass ?? "") && (edge.streetName ?? "").isEmpty && step.crossing == nil && step.instruction.kind != .arrive
    }

    private static func isHairpin(_ line: WalkLine, _ from: Double, _ to: Double) -> Bool {
        let before = Geodesy.bearingDeg(line.at(from - chordMeters), line.at(from))
        let after = Geodesy.bearingDeg(line.at(to), line.at(to + chordMeters))
        return abs(Bearing.delta(before, after)) >= hairpinDeg
    }

    /// Index of the last step of a run of switchbacks starting at `i`, or nil.
    private static func rampEnd(_ steps: [NavStep], _ i: Int, _ line: WalkLine) -> Int? {
        let first = steps[i]
        guard onFoot.contains(line.segment(first.segmentIndex)?.mode ?? ""), i > 0, steps[i - 1].segmentIndex == first.segmentIndex else { return nil }
        let joins = { (k: Int) in
            k < steps.count && steps[k].segmentIndex == first.segmentIndex && onRamp(line, steps[k]) && roadName(steps[k]) == roadName(first)
        }
        var hairpins = 0
        var end: Int?
        var k = i
        while joins(k) && (end.map { steps[k].startDistance - steps[$0].startDistance <= maxLegMeters } ?? true) {
            var corner = k
            while joins(corner + 1) && steps[corner + 1].startDistance - steps[k].startDistance <= cornerMeters { corner += 1 }
            if isHairpin(line, steps[k].startDistance, steps[corner].startDistance) {
                hairpins += 1
                end = corner
            } else if hairpins == 0 {
                return nil
            }
            k = corner + 1
        }
        return hairpins >= 2 ? end : nil
    }

    private static func shape(_ line: WalkLine, _ from: Double, _ to: Double) -> RampShape {
        let bridge = { (a: Double, b: Double) in line.edges.contains { $0.roadEnvironment == "bridge" && $0.endDistance >= a && $0.startDistance <= b } }
        if bridge(to, to + bridgeReachMeters) { return RampShape(direction: .up, bridge: true) }
        if bridge(from - bridgeReachMeters, from) { return RampShape(direction: .down, bridge: false) }
        return RampShape(direction: VerticalClimb.direction(line.edges, from: from, to: to, min: minRiseMeters), bridge: false)
    }

    static func apply(_ steps: [NavStep], _ line: WalkLine) -> [NavStep] {
        var out: [NavStep] = []
        var i = 0
        while i < steps.count {
            guard let end = rampEnd(steps, i, line) else {
                out.append(steps[i])
                i += 1
                continue
            }
            var ramp = steps[i]
            ramp.ramp = shape(line, steps[i].startDistance, steps[end].startDistance)
            out.append(ramp)
            i = end + 1
        }
        return out.enumerated().map { index, step in
            var step = step
            step.index = index
            return step
        }
    }
}
