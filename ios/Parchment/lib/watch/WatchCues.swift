import Foundation
import ParchmentKit

/// The wrist taps at guidance's announcement points (31c): one before a turn, one at it, the get-off and the arrival.
nonisolated enum WatchCues {
    static func cue(_ announcement: Announcement) -> WatchGuidanceState.Cue? {
        switch announcement {
        case .maneuver(let prompt):
            let id = "\(prompt.step.index)@\(Int(prompt.step.startDistance))"
            switch prompt.phase {
            case .prepare, .approach: return .init(kind: .prepare, turn: turn(prompt.step.instruction.kind), id: "\(id):prepare")
            case .now: return .init(kind: .now, turn: turn(prompt.step.instruction.kind), id: "\(id):now")
            case .continue: return nil
            }
        case .transit(let prompt) where prompt.event == .alightNow:
            return .init(kind: .getOff, id: "getOff:\(prompt.stop)")
        case .arrived:
            return .init(kind: .arrive, id: "arrive")
        case .reroute:
            return .init(kind: .reroute, id: "reroute:\(UUID().uuidString)")
        default:
            return nil
        }
    }

    static func turn(_ kind: ManeuverKind) -> WatchGuidanceState.Cue.Turn {
        switch kind {
        case .left, .slightLeft, .sharpLeft, .keepLeft: .left
        case .right, .slightRight, .sharpRight, .keepRight: .right
        case .straight: .straight
        case .uturn: .uturn
        case .roundabout, .arrive, .board: .other
        }
    }
}
