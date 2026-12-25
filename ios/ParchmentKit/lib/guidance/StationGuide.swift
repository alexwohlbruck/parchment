import Foundation

// The web's `lib/guidance/station-guide.ts`: step-by-step guidance through a station, where GPS can't follow, the walk
// from the entrance down to the platform, between two rides, and from the platform up to the street.

public nonisolated struct StationGuideTarget: Equatable, Sendable {
    public var key: String
    public var kind: StationGuidance.WalkKind
    public var ride: Int
    /// Walked, with at least one step.
    public var walk: StationGuidance.Walk
    /// When the ride walked to leaves; nil leaving the station.
    public var departureMs: Double?
    /// The platform section the walk should end at.
    public var spot: String?
}

public nonisolated enum StationGuide {
    /// On the street walk away from a station by this much, GPS has the rider again.
    public static let streetResumeMeters = 30.0

    private static func at(_ segments: [StationGuidance.Segment], _ i: Int) -> StationGuidance.Segment? {
        segments.indices.contains(i) ? segments[i] : nil
    }

    private static func target(_ segments: [StationGuidance.Segment], _ kind: StationGuidance.WalkKind, ride: Int,
                               walk: StationGuidance.Walk?, departureMs: Double? = nil) -> StationGuideTarget? {
        guard let walk, walk.isWalked, !walk.steps.isEmpty else { return nil }
        return StationGuideTarget(key: "\(kind.rawValue):\(ride)", kind: kind, ride: ride, walk: walk, departureMs: departureMs,
                                  spot: StationGuidance.platformSpot(segments, kind: kind, ride: ride))
    }

    /// The ride before `index`, when nothing but a walk inside the station lies between.
    private static func changesFrom(_ segments: [StationGuidance.Segment], _ index: Int) -> Bool {
        let previous = at(segments, index - 1)?.mode
        return previous == "transit" || (previous == "walking" && at(segments, index - 2)?.mode == "transit")
    }

    /// The station walk the rider is on: heading for a ride's platform from another ride or from the entrance, or
    /// leaving the last ride for the street until GPS shows them walking away. `current` is the segment the rider is
    /// in and how far into it.
    public static func target(_ segments: [StationGuidance.Segment], stage: TransitStage?,
                       current: (index: Int, into: Double)?) -> StationGuideTarget? {
        switch stage {
        case .toStop(let b), .wait(let b):
            let ride = at(segments, b.segmentIndex)
            if changesFrom(segments, b.segmentIndex) {
                return target(segments, .transfer, ride: b.segmentIndex, walk: ride?.transfer?.walk, departureMs: b.departureMs)
            }
            guard case .wait = stage else { return nil }
            return target(segments, .access, ride: b.segmentIndex, walk: ride?.entrance?.walk, departureMs: b.departureMs)
        case .some:
            return nil
        case nil:
            guard let current, at(segments, current.index)?.mode == "walking", current.into < streetResumeMeters,
                  let ride = at(segments, current.index - 1), ride.mode == "transit" else { return nil }
            return target(segments, .egress, ride: current.index - 1, walk: ride.exit?.walk)
        }
    }
}
