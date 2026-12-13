import Foundation
import ParchmentKit

// Port of the web's lib/timeline/timeline-days.ts, with dates from the platform's formatters.

nonisolated struct TimelineSummary: Equatable, Sendable {
    var places = 0
    var distance: Double = 0
    var moving: Double = 0
}

nonisolated struct TimelineDay: Equatable, Sendable, Identifiable {
    /// `YYYY-MM-DD`.
    var key: String
    var entries: [LocationHistoryEntry]
    var summary: TimelineSummary

    var id: String { key }
}

nonisolated enum TimelineSegmentMode: String, Sendable {
    case driving, cycling, transit, flight, walking, unknown

    init(_ mode: String) {
        switch mode {
        case "driving", "motorcycle", "truck": self = .driving
        case "cycling", "biking": self = .cycling
        case "transit": self = .transit
        case "flight": self = .flight
        case "walking": self = .walking
        default: self = .unknown
        }
    }
}

nonisolated enum TimelineDays {
    static func summarize(_ entries: [LocationHistoryEntry]) -> TimelineSummary {
        entries.reduce(into: TimelineSummary()) { summary, entry in
            switch entry {
            case .stop: summary.places += 1
            case .segment(let segment):
                summary.distance += segment.distance
                summary.moving += segment.duration
            }
        }
    }

    /// By the local day each entry began; one that began before the range belongs to its first day.
    static func group(_ entries: [LocationHistoryEntry], rangeStart: Date, calendar: Calendar = .current) -> [TimelineDay] {
        let firstKey = TimelineRanges.dayKey(rangeStart, calendar: calendar)
        var order: [String] = []
        var groups: [String: [LocationHistoryEntry]] = [:]
        for entry in entries {
            let own = ISODate.parse(entry.startTime).map { TimelineRanges.dayKey($0, calendar: calendar) } ?? firstKey
            let key = own < firstKey ? firstKey : own
            if groups[key] == nil { order.append(key) }
            groups[key, default: []].append(entry)
        }
        return order.map { TimelineDay(key: $0, entries: groups[$0] ?? [], summary: summarize(groups[$0] ?? [])) }
    }

    /// Whole kilometres or miles once a distance reaches double digits.
    static func distancePrecision(_ meters: Double) -> Int {
        meters >= 10_000 ? 0 : 1
    }

    static func formatDistance(_ meters: Double, units: UnitSystem, locale: Locale = .current) -> String {
        DistanceFormat.format(meters: meters, units: units, precision: distancePrecision(meters), locale: locale)
    }

    /// `Mon, Jun 8` / `Jun 1 – 7` / `May 28 – Jun 3`, with the year only when either end isn't in this one.
    static func rangeLabel(_ range: TimelineRange, now: Date = .now, calendar: Calendar = .current, locale: Locale = .current) -> String {
        let year = calendar.component(.year, from: now)
        let thisYear = calendar.component(.year, from: range.start) == year && calendar.component(.year, from: range.end) == year
        if calendar.isDate(range.start, inSameDayAs: range.end) {
            var style = Date.FormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone)
                .weekday(.abbreviated).month(.abbreviated).day()
            if !thisYear { style = style.year() }
            return range.start.formatted(style)
        }
        var style = Date.IntervalFormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone).month(.abbreviated).day()
        if !thisYear { style = style.year() }
        let lastDay = calendar.startOfDay(for: range.end)
        return (range.start..<max(lastDay, range.start)).formatted(style)
    }

    /// Today, Yesterday, else the weekday, month and day, with the year when it isn't this one and `withYear` asks.
    static func dayTitle(_ key: String, now: Date = .now, withYear: Bool = false, calendar: Calendar = .current, locale: Locale = .current) -> String {
        guard let date = TimelineRanges.date(dayKey: key, calendar: calendar) else { return key }
        if calendar.isDate(date, inSameDayAs: now) { return t("timeline.today") }
        if let yesterday = calendar.date(byAdding: .day, value: -1, to: now), calendar.isDate(date, inSameDayAs: yesterday) {
            return t("timeline.yesterday")
        }
        var style = Date.FormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone).weekday(.abbreviated).month(.abbreviated).day()
        if withYear, calendar.component(.year, from: date) != calendar.component(.year, from: now) { style = style.year() }
        return date.formatted(style)
    }

    /// The time alone when the entry began on the day it's listed under, else the short weekday too.
    static func startLabel(_ start: Date, dayKey: String, calendar: Calendar = .current, locale: Locale = .current) -> String {
        let base = Date.FormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone)
        if TimelineRanges.dayKey(start, calendar: calendar) == dayKey { return start.formatted(base.hour().minute()) }
        return start.formatted(base.weekday(.abbreviated).hour().minute())
    }

    static func timeLabel(_ date: Date, calendar: Calendar = .current, locale: Locale = .current) -> String {
        date.formatted(Date.FormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone).hour().minute())
    }

    /// The chart bar's share of its height: square root against the window's longest day, at least 8 %, 4 % for none.
    static func barHeight(_ distance: Double, max longest: Double) -> Double {
        guard distance > 0, longest > 0 else { return 0.04 }
        return Swift.max(0.08, (distance / longest).squareRoot())
    }
}
