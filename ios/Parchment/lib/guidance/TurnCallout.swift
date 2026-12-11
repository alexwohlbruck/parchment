import Foundation
import ParchmentKit

nonisolated enum RoadSide: String, Equatable, Sendable {
    case left, right
}

/// The web's `lib/guidance/turn-callout.ts`: the bubble pinned to the next turn, with its arrow and the road it turns
/// onto, on the side it turns to.
nonisolated struct TurnCallout: Equatable, Sendable {
    /// Route distance of the turn.
    var at: Double
    var side: RoadSide
    var kind: ManeuverKind
    var road: RoadLabel

    private static let leftKinds: Set<ManeuverKind> = [.left, .slightLeft, .sharpLeft, .keepLeft, .uturn]

    init(_ route: NavRoute, _ step: NavStep) {
        kind = step.instruction.kind
        at = step.startDistance
        side = Self.leftKinds.contains(kind) ? .left : .right
        road = GuidanceDisplay.roadPastTurn(route, step)
    }
}

nonisolated extension GuidanceDisplay {
    /// Just past the turn, where the road class of an unnamed road is read.
    static let pastTurnMeters = 5.0

    /// The road a step leads onto.
    static func roadPastTurn(_ route: NavRoute, _ step: NavStep) -> RoadLabel {
        stepRoad(route, step, min(route.length, step.startDistance + pastTurnMeters))
    }
}
