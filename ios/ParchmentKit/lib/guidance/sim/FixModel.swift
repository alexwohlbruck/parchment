#if DEBUG
import Foundation

// The web's `dev/gpx-simulator/fix-model.ts` and the track shape from `gpx-parser.ts`: ground truth turned into what a
// phone reports, with correlated position error, wandering accuracy, dropouts, bad fixes, noisy speed and course.

public nonisolated struct SimPoint: Equatable, Sendable {
    public var lat: Double
    public var lng: Double
    /// Milliseconds.
    public var timeMs: Double
    /// m/s.
    public var speed: Double
    /// Degrees; nil when stopped.
    public var heading: Double?

    public var coordinates: Coordinates { Coordinates(lat: lat, lng: lng) }

    /// The last point at or before `timeMs`, clamped to the track.
    public static func at(_ track: [SimPoint], timeMs: Double) -> SimPoint? {
        guard let first = track.first, let last = track.last else { return nil }
        if timeMs <= first.timeMs { return first }
        if timeMs >= last.timeMs { return last }
        var lo = 0, hi = track.count - 1
        while lo < hi {
            let mid = (lo + hi + 1) >> 1
            if track[mid].timeMs <= timeMs { lo = mid } else { hi = mid - 1 }
        }
        return track[lo]
    }
}

public nonisolated struct FixModel: Equatable, Sendable {
    public var intervalMs: Double
    /// Steady-state position error, metres (1σ per axis).
    public var sigma: Double
    /// Correlation time of the error, seconds.
    public var correlationSec: Double
    public var latencyMs: Double
    public var dropoutChance: Double
    public var spikeChance: Double

    public static let realistic = FixModel(intervalMs: 1000, sigma: 4, correlationSec: 8, latencyMs: 300, dropoutChance: 0.03, spikeChance: 0.02)
}

public nonisolated struct NoisyFix: Equatable, Sendable {
    public var position: Coordinates
    public var accuracy: Double
    public var speed: Double?
    public var heading: Double?
}

/// Deterministic PRNG (mulberry32) so a seeded run replays exactly.
public nonisolated struct SeededRandom: Sendable {
    private var a: UInt32

    public init(seed: UInt32) {
        a = seed
    }

    public mutating func next() -> Double {
        a = a &+ 0x6d2b79f5
        var t = a
        t = (t ^ (t >> 15)) &* (t | 1)
        t ^= t &+ ((t ^ (t >> 7)) &* (t | 61))
        return Double(t ^ (t >> 14)) / 4_294_967_296
    }

    public mutating func gaussian() -> Double {
        let u = max(1e-12, next())
        return (-2 * log(u)).squareRoot() * cos(2 * .pi * next())
    }
}

public nonisolated struct FixNoise: Sendable {
    private let model: FixModel
    private var random: SeededRandom
    private var east = 0.0
    private var north = 0.0

    public init(_ model: FixModel, seed: UInt32 = 1) {
        self.model = model
        random = SeededRandom(seed: seed)
    }

    /// Nil when this fix is dropped.
    public mutating func next(_ truth: SimPoint, dtSec: Double) -> NoisyFix? {
        let rho = exp(-dtSec / model.correlationSec)
        let drive = (1 - rho * rho).squareRoot() * model.sigma
        east = rho * east + drive * random.gaussian()
        north = rho * north + drive * random.gaussian()
        if random.next() < model.dropoutChance { return nil }

        let spike = random.next() < model.spikeChance ? 4.0 : 1.0
        let e = east + (spike - 1) * model.sigma * random.gaussian()
        let n = north + (spike - 1) * model.sigma * random.gaussian()
        let position = Geodesy.offset(truth.coordinates, meters: (e * e + n * n).squareRoot(), headingDeg: atan2(e, n) * 180 / .pi)

        let speed = max(0, truth.speed + 0.3 * random.gaussian())
        let accuracy = max(3, model.sigma * spike * (1.2 + 0.3 * random.next()))
        var heading: Double?
        if speed > 1, let truthHeading = truth.heading {
            heading = (truthHeading + 4 * random.gaussian() + 360).truncatingRemainder(dividingBy: 360)
        }
        return NoisyFix(position: position, accuracy: accuracy, speed: speed, heading: heading)
    }
}
#endif
