import Foundation

// The web's lib/directions/timezone-warning.ts.

nonisolated struct TimezoneWarning: Equatable, Sendable {
    var offsetDifferenceMinutes: Int
    var offsetDifferenceText: String

    /// "+1 hour", "-3 hours", "+5:30 hours", as the web writes it.
    static func formatOffsetDifference(_ diffMinutes: Int) -> String {
        let sign = diffMinutes > 0 ? "+" : "-"
        let hours = abs(diffMinutes) / 60
        let minutes = abs(diffMinutes) % 60
        if minutes == 0 { return "\(sign)\(hours) hour\(hours == 1 ? "" : "s")" }
        return "\(sign)\(hours):\(String(format: "%02d", minutes)) hours"
    }

    /// Nil when the destination keeps the device's clock, or either zone is unknown.
    static func between(origin: String, destination: String, now: Date = .now) -> TimezoneWarning? {
        guard origin != destination,
              let from = TimeZone(identifier: origin), let to = TimeZone(identifier: destination)
        else { return nil }
        let diff = (to.secondsFromGMT(for: now) - from.secondsFromGMT(for: now)) / 60
        guard diff != 0 else { return nil }
        return TimezoneWarning(offsetDifferenceMinutes: diff, offsetDifferenceText: formatOffsetDifference(diff))
    }
}
