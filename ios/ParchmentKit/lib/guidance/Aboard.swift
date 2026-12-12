import Foundation

/// The web's `lib/guidance/aboard.ts`.
public nonisolated enum Aboard {
    /// No fix for this long: the traveller can't be seen, as underground.
    public static let outOfSightMs = 30_000.0

    /// The ride the traveller is on: riding, still on the line past their stop, or gone with a vehicle that left while
    /// they were out of sight. `puckSegment` is the segment the puck is in; `fixAgeMs` is nil without a fix.
    public static func segment(_ stage: TransitStage?, puckSegment: Int?, fixAgeMs: Double?) -> Int? {
        switch stage {
        case .riding(let ride): ride.segmentIndex
        case .missedStop(let index, _): puckSegment == index ? index : nil
        case .missedVehicle(let b): (fixAgeMs.map { $0 > outOfSightMs } ?? true) ? b.segmentIndex : nil
        default: nil
        }
    }

    /// Where and when a ride's estimate starts: at the first stop on departure if the vehicle left unseen, else here
    /// and now.
    public static func rideStart(_ stage: TransitStage, stops: [RideStop], puckS: Double, nowMs: Double) -> (s: Double, t: Double) {
        if case .missedVehicle(let b) = stage, let first = stops.first { return (first.s, b.departureMs) }
        return (puckS, nowMs)
    }
}
