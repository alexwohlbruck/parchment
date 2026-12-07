import Foundation

/// The web's `lib/guidance/timeline-position.ts`: places a route distance on a vertical trip timeline of stops.
nonisolated struct TimelineAnchor: Equatable, Sendable {
    /// Distance along the route.
    var s: Double
    /// Height on the timeline, points.
    var y: Double
}

nonisolated enum TimelinePosition {
    /// Height for route distance `s`, between the anchors either side of it; anchors are ordered by `s`.
    static func y(_ anchors: [TimelineAnchor], _ s: Double) -> Double? {
        guard let first = anchors.first, let last = anchors.last else { return nil }
        if s <= first.s { return first.y }
        for i in 1..<anchors.count where s <= anchors[i].s {
            let from = anchors[i - 1], to = anchors[i]
            let span = to.s - from.s
            return span > 0 ? from.y + (s - from.s) / span * (to.y - from.y) : to.y
        }
        return last.y
    }
}
