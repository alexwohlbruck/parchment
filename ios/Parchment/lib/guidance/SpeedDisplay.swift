import Foundation

// The web's `lib/guidance/speed-display.ts`; `SpeedDisplay` itself lives with the guidance preferences.

nonisolated enum Speeding: String, Equatable, Sendable {
    case under, over
    case farOver = "far-over"

    /// Over the limit at all, then by more than a tenth of it.
    init(current: Double, limit: Double?) {
        guard let limit, current > limit else { self = .under; return }
        self = current > limit * 1.1 ? .farOver : .over
    }
}

nonisolated extension SpeedDisplay {
    var showsLimit: Bool { self == .both || self == .limit }
    var showsSpeedometer: Bool { self == .both || self == .speedometer }

    /// Metres per second in the traveller's units, as a dashboard shows it.
    static func displaySpeed(_ metersPerSecond: Double, metric: Bool) -> Int {
        Int((metersPerSecond * (metric ? 3.6 : 2.236936)).rounded(.toNearestOrAwayFromZero))
    }
}
