import Foundation

/// The web's `lib/guidance/leg-navigation.ts`: which legs of a trip can be guided, and the segments guidance follows.
public nonisolated enum LegNavigation {
    public static func isNavigable(_ trip: TripOption, legIndex: Int) -> Bool {
        let leg = trip.segments.filter { $0.legIndex == legIndex }
        guard leg.contains(where: { $0.geometry.count > 1 }) else { return false }
        return leg.indices.allSatisfy { i in
            let s = leg[i]
            if s.geometry.count > 1 { return true }
            // A timed transfer between two rides stays put, so it needs no shape.
            return s.mode == "walking" && s.distance == 0
                && i > 0 && leg[i - 1].mode == "transit" && i + 1 < leg.count && leg[i + 1].mode == "transit"
        }
    }

    public static func nextNavigableLeg(_ trip: TripOption, after: Int) -> Int? {
        Set(trip.segments.map(\.legIndex)).sorted().first { $0 > after && isNavigable(trip, legIndex: $0) }
    }

    public static func segments(_ trip: TripOption, legIndex: Int) -> [TimelineSegment] {
        trip.segments.filter { $0.legIndex == legIndex && $0.geometry.count > 1 }
    }

    /// The route guidance follows for one leg.
    public static func route(_ trip: TripOption, legIndex: Int) -> NavRoute {
        NavRoute(segments(trip, legIndex: legIndex).map(NavSegmentInput.init))
    }
}
