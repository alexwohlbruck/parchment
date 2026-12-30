import Foundation
import ParchmentKit

/// Trip and maneuver estimates for the car's templates (14h-b): distances rounded as the phone banner rounds them, the
/// time colour from how late the trip runs, and when an update is worth sending.
nonisolated enum CarEstimates {
    enum TimeColor: Equatable, Sendable { case onTime, late, veryLate }

    static let lateSeconds = 5.0 * 60
    static let veryLateSeconds = 15.0 * 60

    /// How late the arrival runs against the plan.
    static func timeColor(remainingSeconds: Double, plannedArrival: Date?, now: Date = .now) -> TimeColor {
        guard let plannedArrival else { return .onTime }
        let delay = now.addingTimeInterval(remainingSeconds).timeIntervalSince(plannedArrival)
        if delay >= veryLateSeconds { return .veryLate }
        if delay >= lateSeconds { return .late }
        return .onTime
    }

    /// A distance as the banner shows it, as a measurement CarPlay displays in that unit.
    static func displayed(_ meters: Double, metric: Bool) -> Measurement<UnitLength> {
        let shown = GuidanceDisplay.bannerDistance(meters, metric: metric)
        let value = Double(shown.value) ?? 0
        return switch shown.unit {
        case .m: Measurement(value: value, unit: .meters)
        case .km: Measurement(value: value, unit: .kilometers)
        case .ft: Measurement(value: value, unit: .feet)
        case .mi: Measurement(value: value, unit: .miles)
        }
    }

    /// What the template shows of an estimate: a new one is sent only when this changes, not every second.
    struct Shown: Equatable, Sendable {
        var minutes: Int
        var distance: String
        var color: TimeColor
    }

    static func shown(remainingSeconds: Double, remainingMeters: Double, metric: Bool, color: TimeColor = .onTime) -> Shown {
        let distance = GuidanceDisplay.bannerDistance(remainingMeters, metric: metric)
        return Shown(minutes: Int((remainingSeconds / 60).rounded()), distance: "\(distance.value) \(distance.unit.rawValue)", color: color)
    }
}
