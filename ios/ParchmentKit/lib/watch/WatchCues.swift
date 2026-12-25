import Foundation

/// The wrist tap for each turn cue (31c), named after watchOS's haptic types.
public nonisolated enum WatchHaptic: String, Sendable {
    case navigationGenericManeuver, navigationLeftTurn, navigationRightTurn, notification, success

    /// Nil for a cue that taps nothing (a reroute waits for the new route's first cue).
    public init?(_ cue: WatchGuidanceState.Cue) {
        switch (cue.kind, cue.turn) {
        case (.prepare, _): self = .navigationGenericManeuver
        case (.now, .left): self = .navigationLeftTurn
        case (.now, .right): self = .navigationRightTurn
        case (.now, _): self = .navigationGenericManeuver
        case (.getOff, _): self = .notification
        case (.arrive, _): self = .success
        case (.reroute, _): return nil
        }
    }
}

/// Plays each cue once: a state resent after a reconnect, or one more than 10 s old, taps nothing.
public nonisolated struct WatchCueLedger: Sendable {
    public static let maxAge: TimeInterval = 10
    static let remembered = 64

    private var played: [String] = []

    public init() {}

    /// The haptic to play for this state, if any. Muted or switched off, the cue is still marked as seen.
    public mutating func haptic(for state: WatchGuidanceState, now: Date, enabled: Bool = true) -> WatchHaptic? {
        guard let cue = state.cue, !played.contains(cue.id) else { return nil }
        played.append(cue.id)
        if played.count > Self.remembered { played.removeFirst(played.count - Self.remembered) }
        guard enabled, !state.muted, now.timeIntervalSince(state.sentAt) <= Self.maxAge else { return nil }
        return WatchHaptic(cue)
    }
}

/// The watch cue for an announcement (31c), so the phone's and the watch's own guidance tap alike.
public nonisolated enum WatchCues {
    public static func cue(_ announcement: Announcement) -> WatchGuidanceState.Cue? {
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
        case .handoff(let handoff):
            return .init(kind: .now, turn: .other, id: "handoff:\(handoff.from)")
        case .reroute:
            return .init(kind: .reroute, id: "reroute:\(UUID().uuidString)")
        default:
            return nil
        }
    }

    public static func turn(_ kind: ManeuverKind) -> WatchGuidanceState.Cue.Turn {
        switch kind {
        case .left, .slightLeft, .sharpLeft, .keepLeft: .left
        case .right, .slightRight, .sharpRight, .keepRight: .right
        case .straight: .straight
        case .uturn: .uturn
        case .roundabout, .arrive, .board: .other
        }
    }
}

/// How a cue reaches the wrist when the watch guides (31k). While the app is frontmost, raised or lowered, it plays the
/// navigation haptics itself; sent to the background, a turn, a get-off or the arrival taps through a notification.
public nonisolated enum WatchCueDelivery: Equatable, Sendable {
    case haptic, notification, none

    public enum App: Sendable { case active, inactive, background }

    public static func route(_ kind: WatchGuidanceState.Cue.Kind, app: App) -> WatchCueDelivery {
        guard kind != .reroute else { return .none }
        if app != .background { return .haptic }
        return [.now, .getOff, .arrive].contains(kind) ? .notification : .none
    }
}
