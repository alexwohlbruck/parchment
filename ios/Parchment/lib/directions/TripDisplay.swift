import Foundation
import ParchmentKit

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
        TripType.movingDuration(duration: duration, waitSeconds: waitSeconds)
    }

    /// Waits under a minute are timetable noise rather than something to show.
    static func waitMinutes(_ waitSeconds: Double?) -> Int {
        let wait = waitSeconds ?? 0
        return wait >= 60 ? Int((wait / 60).rounded()) : 0
    }

    /// The direction as signed ("Uptown & The Bronx") with its terminal second, else the headsign alone.
    static func rideDirection(directionLabel: String?, headsign: String?, lineLongName: String?) -> (label: String?, toward: String?) {
        guard let label = directionLabel?.nilIfEmpty else { return (headsign?.nilIfEmpty ?? lineLongName, nil) }
        let toward = headsign?.nilIfEmpty.flatMap { $0.lowercased() != label.lowercased() ? $0 : nil }
        return (label, toward)
    }

    static func currency(_ amount: Double, code: String, locale: Locale = .current) -> String {
        amount.formatted(.currency(code: code.nilIfEmpty ?? "USD").locale(locale))
    }

    /// "≈ $12.12": the estimated single-ride fare.
    static func rentalFare(_ pricing: RentalPricing, locale: Locale = .current) -> String {
        t("directions.fare.estimate", ["price": currency(pricing.estimatedCost, code: pricing.currency, locale: locale)])
    }

    /// "$4.99 unlock + $0.41/min": the rate card behind the estimate.
    static func fareBreakdown(_ pricing: RentalPricing, locale: Locale = .current) -> String {
        let unlock = t("directions.fare.unlock", ["price": currency(pricing.unlockPrice, code: pricing.currency, locale: locale)])
        guard pricing.perMinuteRate > 0 else { return unlock }
        return t("directions.fare.perMinute", ["unlock": unlock, "price": currency(pricing.perMinuteRate, code: pricing.currency, locale: locale)])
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
        let key = "\(template)|\(locale.identifier)" as NSString
        if let known = patterns.object(forKey: key) { return known as String }
        let pattern = DateFormatter.dateFormat(fromTemplate: template, options: 0, locale: locale)
            ?? (use24Hour == true ? "HH:mm" : "h:mm a")
        patterns.setObject(pattern as NSString, forKey: key)
        return pattern
    }

    /// Shared: every trip row and stop formats its clocks on each render, and building a formatter is the slow part.
    static func formatter(_ pattern: String, timeZone: TimeZone, locale: Locale) -> DateFormatter {
        let key = "\(pattern)|\(timeZone.identifier)|\(locale.identifier)" as NSString
        if let known = formatters.object(forKey: key) { return known }
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = timeZone
        formatter.dateFormat = pattern
        formatters.setObject(formatter, forKey: key)
        return formatter
    }

    private nonisolated(unsafe) static let formatters = NSCache<NSString, DateFormatter>()
    private nonisolated(unsafe) static let patterns = NSCache<NSString, NSString>()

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
