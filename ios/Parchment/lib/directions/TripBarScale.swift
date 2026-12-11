import Foundation

// The web's lib/directions/trip-bar-scale.ts: where each moment of a trip falls on its bar, time-proportional except that
// every ride keeps room for its badge.

nonisolated struct BarScaleSegment: Equatable, Sendable {
    var mode: String
    var startTime: Date
    /// Seconds.
    var duration: Double
    var lineName: String?

    init(mode: String, startTime: Date, duration: Double, lineName: String? = nil) {
        self.mode = mode
        self.startTime = startTime
        self.duration = duration
        self.lineName = lineName
    }

    fileprivate var fromMs: Double { (startTime.timeIntervalSince1970 * 1000).rounded() }
    fileprivate var toMs: Double { fromMs + (duration * 1000).rounded(.towardZero) }

    fileprivate func isRide(walkingOnly: Bool) -> Bool { mode != "walking" || walkingOnly }
}

nonisolated enum TripBarScale {
    /// Clear space either side of a ride's badge.
    private static let badgeGap = 6.0
    private static let badge = 22.0

    /// One or two glyphs sit in a circle; a longer name becomes a pill.
    static func badgeWidth(_ segment: BarScaleSegment) -> Double {
        let label = segment.mode == "transit" ? segment.lineName ?? "" : ""
        return label.count <= 2 ? badge : 10 + 8 * Double(label.count)
    }

    /// Maps a time onto `[inset, width - inset]`, laid out from `start` to `end`.
    static func scale(_ segments: [BarScaleSegment], start: Date, end: Date, width: Double, inset: Double = 0) -> (Date) -> Double {
        let inner = innerScale(segments, start: ms(start), end: ms(end), width: max(0, width - 2 * inset))
        return { date in inset + inner(Self.ms(date)) }
    }

    private static func ms(_ date: Date) -> Double { (date.timeIntervalSince1970 * 1000).rounded() }

    private struct Interval {
        var natural: Double
        var min: Double
        var fixed = false
    }

    private static func innerScale(_ segments: [BarScaleSegment], start: Double, end: Double, width: Double) -> (Double) -> Double {
        let walkingOnly = !segments.isEmpty && segments.allSatisfy { $0.mode == "walking" }
        var cuts: Set<Double> = [start, end]
        for segment in segments where segment.isRide(walkingOnly: walkingOnly) && segment.toMs > segment.fromMs {
            cuts.insert(segment.fromMs)
            cuts.insert(segment.toMs)
        }
        let times = cuts.filter { $0 >= start && $0 <= end }.sorted()
        let span = end - start != 0 ? end - start : 1

        var intervals = zip(times, times.dropFirst()).map { from, to in
            let ride = segments.first { $0.isRide(walkingOnly: walkingOnly) && $0.fromMs <= from && $0.toMs >= to }
            let rideSpan = (ride?.duration ?? 0) * 1000
            return Interval(
                natural: (to - from) / span * width,
                min: ride.map { rideSpan > 0 ? (badgeWidth($0) + badgeGap) * (to - from) / rideSpan : 0 } ?? 0
            )
        }
        while true {
            let fixedWidth = intervals.filter(\.fixed).reduce(0) { $0 + $1.min }
            let freeNatural = intervals.filter { !$0.fixed }.reduce(0) { $0 + $1.natural }
            let factor = freeNatural != 0 ? max(0, width - fixedWidth) / freeNatural : 0
            let short = intervals.indices.filter { !intervals[$0].fixed && intervals[$0].natural * factor < intervals[$0].min }
            if short.isEmpty {
                return interpolate(times, intervals.map { $0.fixed ? $0.min : $0.natural * factor })
            }
            for i in short { intervals[i].fixed = true }
        }
    }

    private static func interpolate(_ times: [Double], _ widths: [Double]) -> (Double) -> Double {
        var xs = [0.0]
        for w in widths { xs.append(xs[xs.count - 1] + w) }
        return { ms in
            guard let first = times.first, ms > first else { return 0 }
            guard let i = times.firstIndex(where: { $0 >= ms }) else { return xs[xs.count - 1] }
            let t0 = times[i - 1], t1 = times[i]
            let dt = t1 - t0 != 0 ? t1 - t0 : 1
            return xs[i - 1] + (ms - t0) / dt * (xs[i] - xs[i - 1])
        }
    }
}
