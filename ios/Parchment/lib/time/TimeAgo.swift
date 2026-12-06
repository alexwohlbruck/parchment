import Foundation

/// `formatTimeAgo` in `web/src/lib/time-format.ts`: just now, minutes, hours, then days, then a plain date.
nonisolated enum TimeAgo {
    static func format(_ date: Date, now: Date = .now, absoluteAfterDays: Int = 7, locale: Locale = .current) -> String {
        let seconds = max(0, Int(now.timeIntervalSince(date).rounded(.down)))
        let minutes = seconds / 60, hours = minutes / 60, days = hours / 24
        if seconds < 60 { return String(localized: "general.timeAgo.justNow") }
        if minutes < 60 { return String(localized: "general.timeAgo.minutesAgo \(minutes)") }
        if hours < 24 { return String(localized: "general.timeAgo.hoursAgo \(hours)") }
        if days < absoluteAfterDays { return String(localized: "general.timeAgo.daysAgo \(days)") }
        return date.formatted(Date.FormatStyle(date: .numeric, time: .omitted).locale(locale))
    }
}
