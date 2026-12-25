import Foundation
import ParchmentKit

// The web's lib/directions/waypoint-time.ts: a time on one stop, what its badge says and why it can't hold.

nonisolated enum WaypointTimeMode: String, Codable, Sendable {
    case departAfter, arriveBy
}

/// "Leave after", "arrive by" and how long to stay. `time` is ISO 8601, absent when only a stay is asked.
nonisolated struct WaypointTimeConstraint: Codable, Equatable, Hashable, Sendable {
    var mode: WaypointTimeMode
    var time: String?
    /// Minutes.
    var dwellTime: Int?

    init(mode: WaypointTimeMode, time: String? = nil, dwellTime: Int? = nil) {
        self.mode = mode
        self.time = time
        self.dwellTime = dwellTime
    }

    var date: Date? { time.flatMap(ISODate.parse) }
}

nonisolated enum WaypointTime {
    static let quickOffsets = [15, 30, 60]
    static let dwellOptions = [15, 30, 60]

    enum Tone: Equatable, Sendable { case set, derived }

    static func role(_ index: Int, count: Int) -> WaypointRole {
        if index == 0 { return .origin }
        return index == count - 1 ? .destination : .via
    }

    /// The next five minutes, seconds dropped.
    static func roundUpToFive(_ date: Date, calendar: Calendar = .current) -> Date {
        let parts = calendar.dateComponents([.minute, .second, .nanosecond], from: date)
        let floored = date.addingTimeInterval(-Double(parts.second ?? 0) - Double(parts.nanosecond ?? 0) / 1e9)
        let remainder = (parts.minute ?? 0) % 5
        return remainder == 0 ? floored : floored.addingTimeInterval(Double(5 - remainder) * 60)
    }

    /// Where the time sheet opens: a saved time to its exact minute, else the rounded suggestion.
    static func draftStart(saved: Date?, baseline: Date) -> Date {
        saved.map { Date(timeIntervalSinceReferenceDate: ($0.timeIntervalSinceReferenceDate / 60).rounded(.down) * 60) } ?? baseline
    }

    /// "45 min" / "1 hr 30 min".
    static func formatDwell(_ minutes: Int, units: DurationUnits = .localized) -> String {
        DurationFormat.long(Double(minutes) * 60, units: units)
    }

    /// The clock, with "D MMM, " in front on any other day than `now`'s.
    static func when(_ date: Date, now: Date, calendar: Calendar = .current, locale: Locale = .current) -> String {
        let clock = TripDisplay.clock(date, timeZone: calendar.timeZone, locale: locale)
        guard !calendar.isDate(date, inSameDayAs: now) else { return clock }
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = calendar.timeZone
        formatter.setLocalizedDateFormatFromTemplate("dMMM")
        return "\(formatter.string(from: date)), \(clock)"
    }

    /// The badge: the rider's own time or stay (`set`), else when the trip gets here (`derived`).
    static func summary(_ constraint: WaypointTimeConstraint?, arrivesAt: Date?, now: Date = .now,
                        calendar: Calendar = .current, locale: Locale = .current) -> (text: String, tone: Tone)? {
        if let at = constraint?.date {
            let key = constraint?.mode == .arriveBy ? "directions.waypointTime.by" : "directions.waypointTime.from"
            return (t(key, ["time": when(at, now: now, calendar: calendar, locale: locale)]), .set)
        }
        if let dwell = constraint?.dwellTime, dwell > 0 { return (formatDwell(dwell), .set) }
        if let arrivesAt { return (TripDisplay.clock(arrivesAt, timeZone: calendar.timeZone, locale: locale), .derived) }
        return nil
    }

    /// The one reason this time can't hold, or nil.
    static func warning(time: Date?, dwellMinutes: Int?, previous: WaypointTimeConstraint?, next: WaypointTimeConstraint?,
                        now: Date = .now, calendar: Calendar = .current, locale: Locale = .current) -> String? {
        guard let time else { return nil }
        let clock = { TripDisplay.clock($0, timeZone: calendar.timeZone, locale: locale) }
        if time < now { return t("directions.waypointTime.warning.passed") }
        if let before = previous?.date {
            let earliest = before.addingTimeInterval(Double(previous?.dwellTime ?? 0) * 60)
            if time < earliest { return t("directions.waypointTime.warning.previousBusy", ["time": clock(earliest)]) }
        }
        if let deadline = next?.date, next?.mode == .arriveBy {
            let leaving = time.addingTimeInterval(Double(max(0, dwellMinutes ?? 0)) * 60)
            if leaving > deadline { return t("directions.waypointTime.warning.missesNext", ["time": clock(leaving)]) }
        }
        return nil
    }

    /// The constraint a draft asks for, or nil when it asks nothing.
    static func build(mode: WaypointTimeMode, time: Date?, dwellMinutes: Int?) -> WaypointTimeConstraint? {
        let dwell = (dwellMinutes ?? 0) > 0 ? dwellMinutes : nil
        guard time != nil || dwell != nil else { return nil }
        return WaypointTimeConstraint(mode: mode, time: time.map(ISODate.format), dwellTime: dwell)
    }
}
