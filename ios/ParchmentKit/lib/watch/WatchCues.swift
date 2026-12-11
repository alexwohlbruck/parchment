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
