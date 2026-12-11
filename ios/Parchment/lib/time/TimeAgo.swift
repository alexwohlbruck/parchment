import Foundation
import ParchmentKit

/// `formatTimeAgo` in `web/src/lib/time-format.ts`: just now, minutes, hours, then days, then a plain date.
nonisolated enum TimeAgo {
    static func format(_ date: Date, now: Date = .now, absoluteAfterDays: Int = 7, locale: Locale = .current) -> String {
        let seconds = max(0, Int(now.timeIntervalSince(date).rounded(.down)))
        let minutes = seconds / 60, hours = minutes / 60, days = hours / 24
        if seconds < 60 { return String(localized: "general.timeAgo.justNow") }
        if minutes < 60 { return t("general.timeAgo.minutesAgo", count: minutes) }
        if hours < 24 { return t("general.timeAgo.hoursAgo", count: hours) }
        if days < absoluteAfterDays { return t("general.timeAgo.daysAgo", count: days) }
        return date.formatted(Date.FormatStyle(date: .numeric, time: .omitted).locale(locale))
    }
}
