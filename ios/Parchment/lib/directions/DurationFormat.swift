import Foundation

// `formatDurationParts`, `formatDurationCompact` and `formatDurationLong` from the web's lib/time-format.ts, with translated units.

/// The unit words under `directions.duration`.
nonisolated struct DurationUnits: Equatable, Sendable {
    var minutes: String
    var hours: String
    var hourMinutes: String
    var hoursLong: String

    static let english = DurationUnits(minutes: "min", hours: "h", hourMinutes: "m", hoursLong: "hr")

    static var localized: DurationUnits {
        func unit(_ key: String) -> String { t("directions.duration.\(key)") }
        return DurationUnits(minutes: unit("minutes"), hours: unit("hours"), hourMinutes: unit("hourMinutes"), hoursLong: unit("hoursLong"))
    }
}

/// A number and its unit, for callers that style the number apart from the unit.
nonisolated struct DurationPart: Equatable, Sendable {
    var value: Int
    var unit: String
}

nonisolated enum DurationFormat {
    /// `25 min`, or `1 h 5 m`, as value/unit pairs.
    static func parts(_ seconds: Double, units: DurationUnits = .localized) -> [DurationPart] {
        let total = Int((seconds / 60).rounded())
        if total < 60 { return [DurationPart(value: total, unit: units.minutes)] }
        let minutes = total % 60
        return [DurationPart(value: total / 60, unit: units.hours)]
            + (minutes > 0 ? [DurationPart(value: minutes, unit: units.hourMinutes)] : [])
    }

    /// `<1m` / `4m` / `1h 5m`, for countdowns in tight spaces.
    static func compact(_ seconds: Double, units: DurationUnits = .english, lessThanMinute: String = "<1m") -> String {
        if seconds > 0 && seconds < 60 { return lessThanMinute }
        let hours = Int((seconds / 3600).rounded(.down))
        let minutes = Int((seconds.truncatingRemainder(dividingBy: 3600) / 60).rounded(.down))
        if hours == 0 { return "\(minutes)\(units.hourMinutes)" }
        return minutes > 0 ? "\(hours)\(units.hours) \(minutes)\(units.hourMinutes)" : "\(hours)\(units.hours)"
    }

    /// `45 min` / `1 hr 5 min` / `2 hr`.
    static func long(_ seconds: Double, units: DurationUnits = .localized) -> String {
        let total = Int((seconds / 60).rounded())
        if total < 60 { return "\(total) \(units.minutes)" }
        let minutes = total % 60
        return minutes > 0 ? "\(total / 60) \(units.hoursLong) \(minutes) \(units.minutes)" : "\(total / 60) \(units.hoursLong)"
    }

    /// `45 s` / `2 min` / `2 min 10 s`, for walks inside stations (`formatDurationShort`).
    static func short(_ seconds: Double, units: DurationUnits = .localized) -> String {
        let total = max(0, Int(seconds.rounded()))
        let minutes = total / 60, secs = total % 60
        let s = t("directions.duration.seconds")
        if minutes == 0 { return "\(secs) \(s)" }
        return secs > 0 ? "\(minutes) \(units.minutes) \(secs) \(s)" : "\(minutes) \(units.minutes)"
    }
}
