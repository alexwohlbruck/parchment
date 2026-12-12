import Foundation

public nonisolated enum RoadSide: String, Equatable, Sendable {
    case left, right
}

/// The web's `lib/guidance/turn-callout.ts`: the bubble pinned to the next turn, with its arrow and the road it turns
/// onto, on the side it turns to.
public nonisolated struct TurnCallout: Equatable, Sendable {
    /// Route distance of the turn.
    public var at: Double
    public var side: RoadSide
    public var kind: ManeuverKind
    public var road: RoadLabel

    private static let leftKinds: Set<ManeuverKind> = [.left, .slightLeft, .sharpLeft, .keepLeft, .uturn]

    public init(_ route: NavRoute, _ step: NavStep) {
        kind = step.instruction.kind
        at = step.startDistance
        side = Self.leftKinds.contains(kind) ? .left : .right
        road = GuidanceDisplay.roadPastTurn(route, step)
    }
}

nonisolated extension GuidanceDisplay {
    /// Just past the turn, where the road class of an unnamed road is read.
    public static let pastTurnMeters = 5.0

    /// The road a step leads onto.
    public static func roadPastTurn(_ route: NavRoute, _ step: NavStep) -> RoadLabel {
        stepRoad(route, step, min(route.length, step.startDistance + pastTurnMeters))
    }
}
