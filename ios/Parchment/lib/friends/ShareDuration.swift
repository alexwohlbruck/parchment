import Foundation
import ParchmentKit

/// `share-duration.ts` and the server's `isShareActive`: how long a share lasts and how its time left reads.
nonisolated enum ShareDuration: String, CaseIterable, Sendable {
    case oneHour = "1h"
    case fourHours = "4h"
    case tomorrow
    case indefinite

    private static let nightEndsHour = 4
    private static let tomorrowEndsHour = 9

    var label: String { t("friends.sharing.duration.\(rawValue)") }

    /// The sharer's local time; "tomorrow" before 04:00 means 09:00 today.
    func expiry(now: Date = .now, calendar: Calendar = .current) -> Date? {
        switch self {
        case .oneHour: return now.addingTimeInterval(3600)
        case .fourHours: return now.addingTimeInterval(4 * 3600)
        case .indefinite: return nil
        case .tomorrow:
            var day = now
            if calendar.component(.hour, from: now) >= Self.nightEndsHour {
                day = calendar.date(byAdding: .day, value: 1, to: now) ?? now
            }
            return calendar.date(bySettingHour: Self.tomorrowEndsHour, minute: 0, second: 0, of: day)
        }
    }

    enum TimeLeft: Equatable { case minutes(Int), hours(Int) }

    /// Minutes rounded up below an hour, else hours rounded.
    static func timeLeft(_ expiresAt: Date, now: Date = .now) -> TimeLeft? {
        let seconds = expiresAt.timeIntervalSince(now)
        guard seconds > 0 else { return nil }
        let minutes = Int((seconds / 60).rounded(.up))
        if minutes < 60 { return .minutes(minutes) }
        return .hours(Int((Double(minutes) / 60).rounded()))
    }

    static func formatTimeLeft(_ expiresAt: Date?, now: Date = .now) -> String? {
        guard let expiresAt, let left = timeLeft(expiresAt, now: now) else { return nil }
        switch left {
        case .minutes(let n): return t("friends.sharing.minutesLeft", ["n": n])
        case .hours(let n): return t("friends.sharing.hoursLeft", ["n": n])
        }
    }

    /// `formatShareStatus`: until when, then the time left.
    static func formatStatus(_ expiresAt: Date?, now: Date = .now, calendar: Calendar = .current,
                             formatTime: (Date) -> String = { $0.formatted(date: .omitted, time: .shortened) }) -> String {
        guard let expiresAt else { return t("friends.sharing.untilTurnedOff") }
        let time = formatTime(expiresAt)
        let isTomorrow = calendar.date(byAdding: .day, value: 1, to: now).map { calendar.isDate(expiresAt, inSameDayAs: $0) } ?? false
        let until = isTomorrow ? t("friends.sharing.untilTomorrow", ["time": time]) : t("friends.sharing.until", ["time": time])
        return formatTimeLeft(expiresAt, now: now).map { "\(until) · \($0)" } ?? until
    }

    static func isActive(enabled: Bool, expiresAt: Date?, now: Date = .now) -> Bool {
        enabled && (expiresAt.map { $0 > now } ?? true)
    }
}
