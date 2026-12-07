import Foundation

// From the web's lib/directions/trip-display.ts and lib/time-format.ts. Clock times follow the locale; `use24Hour`
// overrides its hour cycle when set.

nonisolated enum TripDisplay {
    /// "3:48 PM", or "15:48".
    static func clock(_ date: Date, use24Hour: Bool? = nil, timeZone: TimeZone = .current, locale: Locale = .current) -> String {
        formatter(clockPattern(use24Hour: use24Hour, locale: locale), timeZone: timeZone, locale: locale).string(from: date)
    }

    /// The clock without its AM/PM marker, which the row around it implies.
    static func clockCompact(_ date: Date, use24Hour: Bool? = nil, timeZone: TimeZone = .current, locale: Locale = .current) -> String {
        formatter(withoutDayPeriod(clockPattern(use24Hour: use24Hour, locale: locale)), timeZone: timeZone, locale: locale).string(from: date)
    }

    /// "3:30 – 3:48 PM": the start drops its marker only when both ends share it.
    static func timeRange(_ start: Date, _ end: Date, use24Hour: Bool? = nil, timeZone: TimeZone = .current, locale: Locale = .current) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let samePeriod = (calendar.component(.hour, from: start) < 12) == (calendar.component(.hour, from: end) < 12)
        let from = samePeriod
            ? clockCompact(start, use24Hour: use24Hour, timeZone: timeZone, locale: locale)
            : clock(start, use24Hour: use24Hour, timeZone: timeZone, locale: locale)
        return "\(from) – \(clock(end, use24Hour: use24Hour, timeZone: timeZone, locale: locale))"
    }

    /// A segment's duration without the wait folded into it.
    static func movingDuration(duration: Double?, waitSeconds: Double?) -> Double {
        max(0, (duration ?? 0) - (waitSeconds ?? 0))
    }

    /// Suggestions in the planner's ranking, best first.
    static func byRank<T>(_ trips: [T], rank: (T) -> Int) -> [T] {
        trips.enumerated().sorted { a, b in
            let (ra, rb) = (rank(a.element), rank(b.element))
            return ra != rb ? ra < rb : a.offset < b.offset
        }.map(\.element)
    }

    /// The locale's short-time pattern, in the hour cycle asked for.
    static func clockPattern(use24Hour: Bool?, seconds: Bool = false, locale: Locale) -> String {
        let hour = switch use24Hour {
        case true?: "H"
        case false?: "h"
        case nil: "j"
        }
        let template = hour + "mm" + (seconds ? "ss" : "")
        return DateFormatter.dateFormat(fromTemplate: template, options: 0, locale: locale)
            ?? (use24Hour == true ? "HH:mm" : "h:mm a")
    }

    static func formatter(_ pattern: String, timeZone: TimeZone, locale: Locale) -> DateFormatter {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = timeZone
        formatter.dateFormat = pattern
        return formatter
    }

    /// The pattern with its AM/PM field and the spacing around it removed.
    private static func withoutDayPeriod(_ pattern: String) -> String {
        let spacing: Set<Character> = [" ", "\u{202F}", "\u{00A0}"]
        var out = ""
        for character in pattern {
            if character == "a" || character == "b" || character == "B" {
                while let last = out.last, spacing.contains(last) { out.removeLast() }
                continue
            }
            if spacing.contains(character), out.isEmpty { continue }
            out.append(character)
        }
        return out.trimmingCharacters(in: CharacterSet(charactersIn: " \u{202F}\u{00A0}"))
    }
}
