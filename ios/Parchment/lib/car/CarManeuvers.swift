import CarPlay
import Foundation
import ParchmentKit

/// A lane as CarPlay's `CPLane` takes it: the arrows as angles, 0° straight on and negative to the left, with the one
/// the maneuver uses highlighted.
nonisolated struct CarLane: Equatable, Sendable {
    enum Status: Equatable, Sendable { case notGood, good, preferred }

    var angles: [Double]
    var highlighted: Double?
    var status: Status
}

/// Guidance's steps and lanes in CarPlay's vocabulary (14h-b), from the same step the phone banner shows.
nonisolated enum CarManeuvers {
    private static let roundaboutExits = 1...19

    /// The maneuver type the cluster and head-up display draw for a step.
    static func type(_ instruction: NavInstruction) -> CPManeuverType {
        let modifier = instruction.modifier ?? ""
        let left = modifier.contains("left"), right = modifier.contains("right")
        switch instruction.type {
        case "depart":
            return modifier == "u-turn" ? .startRouteWithUTurn : .startRoute
        case "arrive", "destination":
            return left ? .arriveAtDestinationLeft : right ? .arriveAtDestinationRight : .arriveAtDestination
        case "roundabout", "rotary":
            if modifier == "u-turn" { return .uTurnAtRoundabout }
            guard let exit = instruction.exitNumber, roundaboutExits.contains(exit) else { return .enterRoundabout }
            return CPManeuverType(rawValue: CPManeuverType.roundaboutExit1.rawValue + UInt(exit - 1)) ?? .enterRoundabout
        case "exit roundabout", "exit rotary":
            return .exitRoundabout
        case "off ramp":
            return left ? .highwayOffRampLeft : right ? .highwayOffRampRight : .offRamp
        case "on ramp":
            return .onRamp
        case "fork":
            return left ? .keepLeft : right ? .keepRight : .straightAhead
        case "end of road":
            return left ? .leftTurnAtEnd : right ? .rightTurnAtEnd : .straightAhead
        case "ferry":
            return .enter_Ferry
        case "continue", "new name":
            if instruction.kind == .straight { return .followRoad }
        default:
            break
        }
        return type(instruction.kind)
    }

    static func type(_ kind: ManeuverKind) -> CPManeuverType {
        switch kind {
        case .straight: .straightAhead
        case .slightLeft: .slightLeftTurn
        case .slightRight: .slightRightTurn
        case .left: .leftTurn
        case .right: .rightTurn
        case .sharpLeft: .sharpLeftTurn
        case .sharpRight: .sharpRightTurn
        case .keepLeft: .keepLeft
        case .keepRight: .keepRight
        case .uturn: .uTurn
        case .roundabout: .enterRoundabout
        case .arrive: .arriveAtDestination
        case .board: .noTurn
        }
    }

    /// The instruction longest first, as CarPlay picks the first that fits: the action onto the banner's road, then the
    /// road alone. With no road, or one the banner can only name by its class ("Unnamed road"), the action alone, as the
    /// step list reads it.
    static func instructionVariants(road: String?, named: Bool = true, action: String) -> [String] {
        guard named, let road = road?.nilIfEmpty, road != action else { return [action] }
        return [t("guidance.voice.onto", ["action": action, "road": road]), road]
    }

    /// Whether the banner names the road a step turns onto, rather than only its class.
    static func namesRoad(_ route: NavRoute, _ step: NavStep, s: Double) -> Bool {
        if case .generic = GuidanceDisplay.stepRoad(route, step, s) { return false }
        return true
    }

    /// How far either side of a maneuver the route's line is read for the junction's angles.
    static let junctionReach = 25.0

    /// The way out of the maneuver at `s` relative to the way in, from the route's line: 0° straight on, positive to the
    /// right, in (-180, 180].
    static func exitAngle(_ route: NavRoute, at s: Double) -> Double? {
        guard route.points.count >= 2, s > 0, s < route.length else { return nil }
        let point = route.point(at: s)
        let before = route.point(at: max(0, s - junctionReach)), after = route.point(at: min(route.length, s + junctionReach))
        guard before != point, after != point else { return nil }
        return normalizedAngle(Geodesy.bearingDeg(point, after) - Geodesy.bearingDeg(before, point))
    }

    /// The road the maneuver comes in on, the only other junction road the route knows, is behind the driver.
    static let entryAngle = 180.0

    static func normalizedAngle(_ degrees: Double) -> Double {
        let wrapped = degrees.truncatingRemainder(dividingBy: 360)
        if wrapped > 180 { return wrapped - 360 }
        if wrapped <= -180 { return wrapped + 360 }
        return wrapped
    }

    /// The cluster's and the Dashboard's flat camera for the phone's camera setting: north-up stays, else heading-up.
    static func flatMode(_ setting: CameraMode) -> CameraMode {
        setting == .northUp ? .northUp : .headingUp
    }

    static func trafficSide(_ side: DrivingSide) -> CPTrafficSide {
        side == .left ? .left : .right
    }

    /// The exit's number or ref, for `highwayExitLabel`.
    static func exitLabel(_ instruction: NavInstruction) -> String? {
        guard instruction.type != "roundabout", instruction.type != "rotary" else { return nil }
        return instruction.exitRef?.nilIfEmpty ?? instruction.exitNumber.map(String.init)
    }

    /// Each arrow's direction, as the arrows `LaneGlyph` draws.
    static func angle(_ arrow: LaneArrow) -> Double {
        switch arrow {
        case .through: 0
        case .slightLeft: -45
        case .slightRight: 45
        case .left: -90
        case .right: 90
        case .uturn: -180
        }
    }

    /// The approach lanes for `CPLaneGuidance`: a lane that leads on is good, the planner's pick preferred, and the arrow
    /// the maneuver uses highlighted.
    static func lanes(_ plan: LanePlan, kind: ManeuverKind) -> [CarLane] {
        plan.lanes.map { lane in
            let used = lane.valid ? Lanes.arrowsUsed(lane.arrows, kind).first : nil
            let highlighted = used.map(angle)
            let rest = lane.arrows.filter { $0 != used }.map(angle)
            let status: CarLane.Status = used == nil ? .notGood : lane.recommended ? .preferred : .good
            return CarLane(angles: rest, highlighted: highlighted, status: status)
        }
    }
}
