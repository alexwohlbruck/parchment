import Foundation

/// The realtime reconnect delay (`backoffMs`): exponential from 500 ms, capped at 30 s, with ±10 % jitter.
nonisolated enum Backoff {
    static let baseMs = 500.0
    static let capMs = 30_000.0

    /// `random` is uniform in [0, 1).
    static func delayMs(attempt: Int, random: Double) -> Int {
        let base = min(capMs, baseMs * pow(2, Double(attempt)))
        return Int((base * (0.9 + 0.2 * random)).rounded())
    }
}
