import Foundation
import ParchmentKit

/// The web's `lib/guidance/instructions/blocks.ts`: distance on foot as a local gives it, the blocks to the maneuver,
/// counted from the cross streets the route crosses where the grid is regular enough that no junction can hide between.
nonisolated enum Blocks {
    /// Crossings this close are one junction: a diagonal corner, a parkway's service roads.
    private static let junctionMeters = 40.0
    private static let minBlockMeters = 40.0
    private static let maxBlockMeters = 320.0
    /// The longest block may be this many times the shortest.
    private static let maxSpread = 1.8
    private static let minBlocks = 2
    private static let maxBlocks = 12
    /// The way to the first corner, part of a block, can't be much longer than a whole one.
    private static let firstBlockSlack = 1.25
    /// A crossing this close before the maneuver is its own corner's.
    private static let cornerMeters = 25.0

    /// Blocks from `from` to `step`, or nil where they can't be counted with confidence.
    static func to(_ route: NavRoute, from: Double, _ step: NavStep) -> Int? {
        let along = step.index > 0 ? route.steps[step.index - 1].instruction.road ?? "" : ""
        var junctions: [(start: Double, end: Double, name: String)] = []
        for crossing in WalkSteps.crossingsWithin(route.edges, from: from, to: step.startDistance - cornerMeters) {
            guard let name = crossing.names.first, !name.isEmpty, along.isEmpty || !WalkSteps.sameStreet(name, along) else { continue }
            if let last = junctions.last, crossing.start - last.end <= junctionMeters || WalkSteps.sameStreet(name, last.name) {
                junctions[junctions.count - 1].end = crossing.end
            } else {
                junctions.append((crossing.start, crossing.end, name))
            }
        }
        let blocks = junctions.count + 1
        guard blocks >= minBlocks, blocks <= maxBlocks else { return nil }
        let lengths = junctions.indices.map { i in (i + 1 < junctions.count ? junctions[i + 1].start : step.startDistance) - junctions[i].end }
        guard let shortest = lengths.min(), let longest = lengths.max() else { return nil }
        if shortest < minBlockMeters || longest > maxBlockMeters || longest > shortest * maxSpread { return nil }
        return junctions[0].start - from <= longest * firstBlockSlack ? blocks : nil
    }
}
