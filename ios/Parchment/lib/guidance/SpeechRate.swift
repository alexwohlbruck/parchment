import Foundation

/// The web's `lib/guidance/speech-rate.ts`: how long a prompt takes to say, and how much faster to say it so it
/// finishes before its maneuver.
nonisolated enum SpeechRate {
    static let wordsPerSecond = 2.5
    static let minRate = 0.75
    static let maxRate = 1.5

    static func durationSec(_ text: String, rate: Double = 1) -> Double {
        Double(text.split(whereSeparator: \.isWhitespace).count) / (wordsPerSecond * rate)
    }

    /// The user's rate, within bounds, raised so `text` fits the seconds available.
    static func navigationRate(_ text: String, baseRate: Double, availableSec: Double? = nil) -> Double {
        let base = min(maxRate, max(minRate, baseRate.isFinite ? baseRate : 1))
        guard let availableSec, availableSec.isFinite, availableSec > 0 else { return base }
        let needed = durationSec(text) / max(1, availableSec - 1)
        return (min(maxRate, max(base, needed)) * 100).rounded() / 100
    }
}
