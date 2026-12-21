import Foundation
import ParchmentKit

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

/// What the speed panel shows, each half as the speed display setting and the travel mode allow.
nonisolated struct SpeedReadout: Equatable, Sendable {
    var limit: Int?
    var current: Int?

    var speeding: Speeding { Speeding(current: Double(current ?? 0), limit: limit.map(Double.init)) }

    /// Nil when neither half shows.
    static func of(limitKmh: Double?, speed: Double?, profile: ModeProfile, display: SpeedDisplay, metric: Bool) -> SpeedReadout? {
        let limit = limitKmh.flatMap { profile.speedLimit && display.showsLimit ? GuidanceDisplay.postedLimit(kmh: $0, metric: metric) : nil }
        let current = speed.flatMap { profile.speedometer && display.showsSpeedometer ? SpeedDisplay.displaySpeed(max(0, $0), metric: metric) : nil }
        guard limit != nil || current != nil else { return nil }
        return SpeedReadout(limit: limit, current: current)
    }
}
