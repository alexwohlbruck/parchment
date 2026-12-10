import Foundation
import ParchmentKit

// The labels and grouping of `usePlaceVisitHistory.ts` and `PlaceVisitHistoryTab.vue`.

nonisolated struct PlaceVisitDay: Equatable, Sendable, Identifiable {
    /// `YYYY-MM-DD`.
    var key: String
    var visits: [PlaceVisitSummary]
    var id: String { key }
}

nonisolated enum PlaceVisits {
    /// `{n} min` under an hour, `{n} hr` under 48 hours, else whole days.
    static func totalDuration(_ seconds: Double, units: DurationUnits = .localized, days: (Int) -> String = { t("timeline.visits.days", ["n": $0], count: $0) }) -> String {
        if seconds < 3600 { return "\(Int((seconds / 60).rounded())) \(units.minutes)" }
        let hours = Int((seconds / 3600).rounded())
        if hours < 48 { return "\(hours) \(units.hoursLong)" }
        return days(Int((Double(hours) / 24).rounded()))
    }

    /// Seconds under a minute, minutes under an hour, else hours and minutes; the server's duration, else end minus start.
    static func visitDuration(_ visit: PlaceVisitSummary, units: DurationUnits = .localized, seconds secondsUnit: String = t("directions.duration.seconds")) -> String {
        let sec = visit.duration ?? max(0, (ISODate.parse(visit.endTime) ?? .now).timeIntervalSince(ISODate.parse(visit.startTime) ?? .now))
        if sec < 60 { return "\(Int(sec.rounded()))\(secondsUnit)" }
        if sec < 3600 { return "\(Int((sec / 60).rounded())) \(units.minutes)" }
        let hours = Int(sec / 3600)
        let minutes = Int((sec.truncatingRemainder(dividingBy: 3600) / 60).rounded())
        return minutes > 0 ? "\(hours)\(units.hours) \(minutes)\(units.hourMinutes)" : "\(hours)\(units.hours)"
    }

    /// By the local day each visit began, newest day first, keeping the server's order inside a day.
    static func byDay(_ visits: [PlaceVisitSummary], calendar: Calendar = .current) -> [PlaceVisitDay] {
        var order: [String] = []
        var groups: [String: [PlaceVisitSummary]] = [:]
        for visit in visits {
            guard let start = ISODate.parse(visit.startTime) else { continue }
            let key = TimelineRanges.dayKey(start, calendar: calendar)
            if groups[key] == nil { order.append(key) }
            groups[key, default: []].append(visit)
        }
        return order.sorted(by: >).map { PlaceVisitDay(key: $0, visits: groups[$0] ?? []) }
    }
}
