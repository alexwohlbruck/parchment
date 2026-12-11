import Foundation

/// The web's `lib/directions/climbs.ts`: the climbs on an elevation profile, categorised as Strava does.
nonisolated enum Climbs {
    enum Category: String, Equatable, Sendable { case hc = "HC", one = "1", two = "2", three = "3", four = "4" }

    struct Climb: Equatable, Sendable {
        var startDistance: Double
        var endDistance: Double
        var length: Double
        var gain: Double
        /// Percent.
        var averageGrade: Double
        /// Percent, steepest over any 100 m of the climb.
        var maxGrade: Double
        /// Length (m) × average grade (%).
        var score: Double
        var category: Category?
    }

    private static let minLength = 300.0
    private static let minGain = 15.0
    private static let minGrade = 3.0
    private static let steepestWindow = 100.0
    private static let floors: [(Category, Double)] = [(.hc, 80_000), (.one, 64_000), (.two, 32_000), (.three, 16_000), (.four, 8_000)]

    static func category(_ score: Double) -> Category? {
        floors.first { score >= $0.1 }?.0
    }

    /// How far the road may fall back from the top so far before the climb is over.
    private static func dipTolerance(_ gain: Double) -> Double { min(40, max(10, gain * 0.15)) }
    /// How far it may run without a new high point before the climb is over.
    private static func flatTolerance(_ length: Double) -> Double { max(500, length * 0.25) }

    private static func steepest(_ samples: [ElevationProfile.Point], from: Int, to: Int) -> Double {
        var best = 0.0
        var j = from
        for i in from..<to {
            while j < to && samples[j].distance - samples[i].distance < steepestWindow { j += 1 }
            let span = samples[j].distance - samples[i].distance
            if span > 0 { best = max(best, (samples[j].elevation - samples[i].elevation) / span * 100) }
            if j == to { break }
        }
        return best
    }

    /// A climb runs from a low point to the highest point reached before the smoothed road drops or levels off for good.
    static func detect(_ data: [ElevationProfile.Point]) -> [Climb] {
        guard data.count >= 2 else { return [] }
        let total = data[data.count - 1].distance - data[0].distance
        let samples = ElevationProfile.smoothed(data, step: min(50, max(10, total / 3000)), window: ElevationProfile.gradeSmoothing)
        var climbs: [Climb] = []
        var i = 0
        while i < samples.count - 1 {
            if samples[i + 1].elevation <= samples[i].elevation {
                i += 1
                continue
            }
            let start = i
            var peak = i
            for j in (i + 1)..<samples.count {
                let e = samples[j].elevation
                if e > samples[peak].elevation {
                    peak = j
                    continue
                }
                let gain = samples[peak].elevation - samples[start].elevation
                let length = samples[peak].distance - samples[start].distance
                if e <= samples[start].elevation || samples[peak].elevation - e > dipTolerance(gain)
                    || samples[j].distance - samples[peak].distance > flatTolerance(length) { break }
            }
            let length = samples[peak].distance - samples[start].distance
            let gain = samples[peak].elevation - samples[start].elevation
            let grade = length > 0 ? gain / length * 100 : 0
            if length >= minLength && gain >= minGain && grade >= minGrade {
                let score = length * grade
                climbs.append(Climb(startDistance: samples[start].distance, endDistance: samples[peak].distance, length: length, gain: gain,
                                    averageGrade: grade, maxGrade: max(grade, steepest(samples, from: start, to: peak)), score: score,
                                    category: category(score)))
            }
            i = max(peak, i + 1)
        }
        return climbs
    }
}
