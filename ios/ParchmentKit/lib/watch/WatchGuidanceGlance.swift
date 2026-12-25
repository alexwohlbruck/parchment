import Foundation

/// When the Smart Stack's guidance card is redrawn while the watch guides (31h). A new turn, road or status goes at
/// once; a distance that only counted down waits `distanceGap`, so the card follows the walk without a reload a second.
public nonisolated enum WatchGuidanceGlance {
    public static let distanceGap: TimeInterval = 10
    /// How long after the planned arrival the Smart Stack keeps raising the card.
    public static let relevantAfterArrival: TimeInterval = 10 * 60

    /// The state as the card keeps it: no cue, which is a one-off.
    public static func card(_ state: WatchGuidanceState?) -> WatchGuidanceState? {
        guard var state, state.active else { return nil }
        state.cue = nil
        return state
    }

    public static func needsReload(from old: WatchGuidanceState?, to new: WatchGuidanceState?, lastReload: Date, now: Date) -> Bool {
        guard let old, let new else { return (old == nil) != (new == nil) }
        if old.maneuver != new.maneuver || old.road != new.road || old.headline != new.headline || old.status != new.status
            || old.transit?.stage != new.transit?.stage || old.destination != new.destination {
            return true
        }
        return old.distance != new.distance && now.timeIntervalSince(lastReload) >= distanceGap
    }

    /// While guiding, from now until a little after the planned arrival.
    public static func relevantWindow(_ state: WatchGuidanceState?, now: Date) -> DateInterval? {
        guard let state, state.active else { return nil }
        return DateInterval(start: now, end: max(now, state.arrival).addingTimeInterval(relevantAfterArrival))
    }
}
