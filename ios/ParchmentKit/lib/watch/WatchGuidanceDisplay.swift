import Foundation

/// What the watch's guidance card shows for a state (31c).
public nonisolated enum WatchGuidanceDisplay {
    /// No state for this long while guiding: the phone is out of reach.
    public static let staleAfter: TimeInterval = 90

    /// Home, deep links and the turn screen follow the same owner during a handoff.
    public static func current(local: WatchGuidanceState?, mirrored: WatchGuidanceState?) -> WatchGuidanceState? {
        if let local, local.active { return local }
        guard let mirrored, mirrored.active else { return nil }
        return mirrored
    }

    public enum Card: Equatable, Sendable {
        case turn
        case handoff(HandoffKind)
        case transit(GuidanceActivityAttributes.TransitState)
        case arrived
    }

    public static func card(_ state: WatchGuidanceState) -> Card {
        if state.arrived { return .arrived }
        if let kind = state.handoff.flatMap(HandoffKind.init(rawValue:)) { return .handoff(kind) }
        if let transit = state.transit, transit.stage != .walkToStop { return .transit(transit) }
        return .turn
    }

    public static func isStale(_ state: WatchGuidanceState, receivedAt: Date, now: Date) -> Bool {
        state.active && !state.arrived && now.timeIntervalSince(receivedAt) > staleAfter
    }

    /// The line under the distance: rerouting says so, else the road, else the banner's own headline.
    public static func road(_ state: WatchGuidanceState) -> String? {
        if state.rerouting { return t("guidance.banner.rerouting") }
        return state.road ?? state.headline
    }

    /// The distance in the card's big text; while there's no fix or the status takes over, the headline instead.
    public static func title(_ state: WatchGuidanceState) -> String {
        state.distance.isEmpty ? (state.headline ?? "") : state.distance
    }

    /// The card as one sentence for VoiceOver, e.g. "500 ft, Main Street".
    public static func spoken(_ state: WatchGuidanceState) -> String {
        [title(state), road(state)].compactMap { $0?.isEmpty == false ? $0 : nil }.joined(separator: ", ")
    }
}
