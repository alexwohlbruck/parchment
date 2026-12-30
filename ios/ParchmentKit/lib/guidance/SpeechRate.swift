import Foundation

/// The web's `lib/guidance/speech-rate.ts`: how long a prompt takes to say, and how much faster to say it so it
/// finishes before its maneuver.
public nonisolated enum SpeechRate {
    public static let wordsPerSecond = 2.5
    public static let minRate = 0.75
    public static let maxRate = 1.5

    public static func durationSec(_ text: String, rate: Double = 1) -> Double {
        Double(text.split(whereSeparator: \.isWhitespace).count) / (wordsPerSecond * rate)
    }

    /// The user's rate, within bounds, raised so `text` fits the seconds available.
    public static func navigationRate(_ text: String, baseRate: Double, availableSec: Double? = nil) -> Double {
        let base = min(maxRate, max(minRate, baseRate.isFinite ? baseRate : 1))
        guard let availableSec, availableSec.isFinite, availableSec > 0 else { return base }
        let needed = durationSec(text) / max(1, availableSec - 1)
        return (min(maxRate, max(base, needed)) * 100).rounded() / 100
    }

    /// Speed multiplier → `AVSpeechUtterance.rate`, measured from synthesized durations; the scale is steep above 0.5.
    private static let synthesizerScale: [(speed: Double, rate: Double)] = [(0.75, 0.29), (0.91, 0.4), (1, 0.5), (1.3, 0.55), (1.6, 0.6)]

    /// `rate` (1 = normal) on `AVSpeechUtterance.rate`'s scale.
    public static func synthesizerRate(_ rate: Double) -> Float {
        let scale = synthesizerScale
        let speed = min(scale.last!.speed, max(scale.first!.speed, rate.isFinite ? rate : 1))
        let upper = scale.firstIndex { $0.speed >= speed } ?? scale.count - 1
        guard upper > 0 else { return Float(scale[0].rate) }
        let (a, b) = (scale[upper - 1], scale[upper])
        return Float(a.rate + (b.rate - a.rate) * (speed - a.speed) / (b.speed - a.speed))
    }
}
