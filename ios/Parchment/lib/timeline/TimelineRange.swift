import Foundation
import ParchmentKit

// Port of the web's lib/timeline/timeline-range.ts, plus the range moves Timeline.vue makes.

nonisolated struct TimelineRange: Equatable, Hashable, Sendable {
    var start: Date
    var end: Date
}

nonisolated enum TimelinePreset: String, CaseIterable, Sendable {
    case today, week, month

    var titleKey: String {
        switch self {
        case .today: "timeline.range.day"
        case .week: "timeline.range.week"
        case .month: "timeline.range.month"
        }
    }

    var component: Calendar.Component {
        switch self {
        case .today: .day
        case .week: .weekOfYear
        case .month: .month
        }
    }
}

nonisolated enum TimelineRanges {
    /// Days of context the chart shows either side of the range's middle day.
    static let chartDaysAround = 14

    static func day(_ date: Date, calendar: Calendar = .current) -> TimelineRange {
        TimelineRange(start: calendar.startOfDay(for: date), end: endOfDay(date, calendar: calendar))
    }

    static func endOfDay(_ date: Date, calendar: Calendar = .current) -> Date {
        let start = calendar.startOfDay(for: date)
        return (calendar.date(byAdding: .day, value: 1, to: start) ?? start).addingTimeInterval(-0.001)
    }

    /// The chart window: the range itself once it spans the full window, else 14 days either side of its middle day.
    static func stats(for range: TimelineRange, calendar: Calendar = .current) -> TimelineRange {
        let minSpan = Double(chartDaysAround * 2 + 1) * 86_400
        let span = range.end.timeIntervalSince(range.start)
        if span >= minSpan { return range }
        let center = calendar.startOfDay(for: range.start.addingTimeInterval(span / 2))
        let start = calendar.date(byAdding: .day, value: -chartDaysAround, to: center) ?? center
        let last = calendar.date(byAdding: .day, value: chartDaysAround, to: center) ?? center
        return TimelineRange(start: start, end: endOfDay(last, calendar: calendar))
    }

    static func cacheKey(_ range: TimelineRange) -> String {
        "\(ISODate.format(range.start))|\(ISODate.format(range.end))"
    }

    /// Moves both ends by the range's length in whole days, at least one.
    static func shift(_ range: TimelineRange, by direction: Int, calendar: Calendar = .current) -> TimelineRange {
        let days = max(1, Int((range.end.timeIntervalSince(range.start) / 86_400).rounded()))
        let delta = direction * days
        return TimelineRange(start: calendar.date(byAdding: .day, value: delta, to: range.start) ?? range.start,
                             end: calendar.date(byAdding: .day, value: delta, to: range.end) ?? range.end)
    }

    /// Today, the locale's week holding today, or this calendar month.
    static func preset(_ preset: TimelinePreset, now: Date = .now, calendar: Calendar = .current) -> TimelineRange {
        guard let interval = calendar.dateInterval(of: preset.component, for: now) else { return day(now, calendar: calendar) }
        return TimelineRange(start: interval.start, end: interval.end.addingTimeInterval(-0.001))
    }

    /// The preset whose first and last days the range starts and ends on, if any.
    static func matchingPreset(_ range: TimelineRange, now: Date = .now, calendar: Calendar = .current) -> TimelinePreset? {
        TimelinePreset.allCases.first { candidate in
            let p = preset(candidate, now: now, calendar: calendar)
            return calendar.isDate(range.start, inSameDayAs: p.start) && calendar.isDate(range.end, inSameDayAs: p.end)
        }
    }

    /// `?day=YYYY-MM-DD` as a local day; nil when it isn't one.
    static func day(query: String?, calendar: Calendar = .current) -> TimelineRange? {
        guard let query, query.wholeMatch(of: /\d{4}-\d{2}-\d{2}/) != nil else { return nil }
        let parts = query.split(separator: "-").compactMap { Int($0) }
        var components = DateComponents(year: parts[0], month: parts[1], day: parts[2])
        components.calendar = calendar
        guard components.isValidDate(in: calendar), let date = calendar.date(from: components) else { return nil }
        return day(date, calendar: calendar)
    }

    /// The `YYYY-MM-DD` key of a local day, as the web's dayjs format and the visits link use.
    static func dayKey(_ date: Date, calendar: Calendar = .current) -> String {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    static func date(dayKey: String, calendar: Calendar = .current) -> Date? {
        day(query: dayKey, calendar: calendar)?.start
    }
}
