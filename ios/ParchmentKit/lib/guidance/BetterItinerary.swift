import Foundation

// The web's `lib/guidance/better-itinerary.ts`: whether a fresh transit plan from where the rider is now gets them there
// clearly sooner than the one they are following.

public nonisolated protocol Itinerary {
    var segments: [TransitSegmentInput] { get }
    var endMs: Double { get }
}

public nonisolated struct ItineraryOffer<T: Itinerary> {
    public var itinerary: T
    /// Milliseconds sooner it arrives.
    public var gainMs: Double
    /// The lines it rides, in order.
    public var lines: [String]
}

nonisolated extension ItineraryOffer: Equatable where T: Equatable {}
nonisolated extension ItineraryOffer: Sendable where T: Sendable {}

public nonisolated enum BetterItinerary {
    public static let checkMs = 120_000.0
    private static let minGainMs = 3 * 60_000.0
    private static let minGainShare = 0.1
    private static let ownLegs: Set<String> = ["walking", "transit"]

    /// A ride with nothing personal to bring along, a bike or a car, so another transit plan can replace it wholesale.
    public static func isTransitOnly(_ segments: [TransitSegmentInput]) -> Bool {
        segments.contains { $0.mode == "transit" } && segments.allSatisfy { ownLegs.contains($0.mode) || $0.ownership == "shared" }
    }

    private static func vehicleKey(_ s: TransitSegmentInput) -> String { "\(s.mode):\(s.ownership ?? "")" }

    /// Brings along no kind of vehicle, a shared bike say, that `remaining` doesn't already use.
    public static func keepsModes(_ remaining: [TransitSegmentInput], _ candidate: [TransitSegmentInput]) -> Bool {
        let used = Set(remaining.map(vehicleKey))
        return candidate.allSatisfy { ownLegs.contains($0.mode) || used.contains(vehicleKey($0)) }
    }

    /// Each ride by its vehicle run, each other leg by its mode: the same plan found again has the same one.
    private static func signature(_ segments: [TransitSegmentInput]) -> String {
        segments.map { $0.mode == "transit" ? $0.tripId ?? $0.lineName ?? "" : $0.mode }.joined(separator: "|")
    }

    /// Transit only, and every leg has a shape guidance can follow.
    public static func isFollowable(_ segments: [TransitSegmentInput]) -> Bool {
        isTransitOnly(segments) && segments.allSatisfy { $0.geometry.count >= 2 }
    }

    /// How much sooner another plan must arrive than one ending at `plannedEndMs` to be worth switching to.
    public static func neededGain(plannedEndMs: Double, nowMs: Double) -> Double {
        max(minGainMs, minGainShare * (plannedEndMs - nowMs))
    }

    private static func followable<T: Itinerary>(_ remaining: [TransitSegmentInput], _ candidates: [T]) -> [T] {
        candidates.filter { isFollowable($0.segments) && keepsModes(remaining, $0.segments) }
    }

    /// The candidate that arrives first, for when the plan being followed no longer connects.
    public static func earliest<T: Itinerary>(_ remaining: [TransitSegmentInput], _ candidates: [T]) -> T? {
        followable(remaining, candidates).min { $0.endMs < $1.endMs }
    }

    /// The candidate worth interrupting for, if any; `remaining` is the rest of the plan being followed.
    public static func choose<T: Itinerary>(_ remaining: [TransitSegmentInput], _ candidates: [T], nowMs: Double) -> ItineraryOffer<T>? {
        guard let plannedEnd = remaining.last?.endMs, isTransitOnly(remaining) else { return nil }
        let needed = neededGain(plannedEndMs: plannedEnd, nowMs: nowMs)
        let current = signature(remaining)
        var best: ItineraryOffer<T>?
        for candidate in followable(remaining, candidates) where signature(candidate.segments) != current {
            let gainMs = plannedEnd - candidate.endMs
            if gainMs >= needed && best.map({ gainMs > $0.gainMs }) ?? true {
                best = ItineraryOffer(itinerary: candidate, gainMs: gainMs,
                                      lines: candidate.segments.filter { $0.mode == "transit" }.map { $0.lineName ?? "" })
            }
        }
        return best
    }
}
