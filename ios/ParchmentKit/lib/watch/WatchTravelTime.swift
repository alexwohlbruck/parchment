import Foundation

/// A place row's second line on the watch (31b): its travel time, *Leave in 6 min*, or why there's none.
public nonisolated enum WatchTravelTime: Equatable, Sendable {
    /// Still loading: the row shows the stock placeholder.
    case loading
    case duration(TimeInterval, mode: String)
    case leaveIn(TimeInterval, mode: String)
    case offline
    case none

    /// Leave by wins when it has a plan to leave within the hour; otherwise the estimate.
    public static func make(estimate: TimeInterval?, leave: Date?, mode: String, loaded: Bool, online: Bool, now: Date) -> WatchTravelTime {
        if let leave, leave > now, leave.timeIntervalSince(now) <= 3600 { return .leaveIn(leave.timeIntervalSince(now), mode: mode) }
        if let estimate { return .duration(estimate, mode: mode) }
        if !online { return .offline }
        return loaded ? .none : .loading
    }

    public var text: String? {
        switch self {
        case .loading: DurationFormat.short(600)
        case .duration(let seconds, _): DurationFormat.short(Self.minutes(seconds))
        case .leaveIn(let seconds, _): t("platform.widget.leaveBy.leaveIn", ["duration": DurationFormat.short(Self.minutes(seconds, up: true))])
        case .offline: t("watch.offline.times")
        case .none: nil
        }
    }

    /// Whole minutes: a row never counts seconds. Time to leave rounds up, so it never says to go early.
    static func minutes(_ seconds: TimeInterval, up: Bool = false) -> TimeInterval {
        max(60, (seconds / 60).rounded(up ? .up : .toNearestOrAwayFromZero) * 60)
    }

    /// The row read in full, e.g. "Home, 12 min".
    public func spoken(name: String) -> String {
        [name, text].compactMap { $0 }.joined(separator: ", ")
    }
}
