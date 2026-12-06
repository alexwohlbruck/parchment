import Foundation

/// Port of `web/src/lib/search/hours-filter.ts`. `day` is 0 (Sunday) to 6, or nil for whatever today is.
nonisolated enum HoursFilter: Hashable, Sendable {
    enum Mode: String, CaseIterable, Sendable {
        case now, at, until
    }

    case now
    case at(time: String, day: Int?)
    case until(time: String, day: Int?)

    /// `now`, `until@22:00`, or `at@09:00@6` with a weekday.
    init?(_ raw: String?) {
        guard let raw else { return nil }
        if raw == "now" {
            self = .now
            return
        }
        guard let match = raw.wholeMatch(of: /(at|until)@((?:[01]\d|2[0-3]):[0-5]\d)(?:@([0-6]))?/) else { return nil }
        let time = String(match.2)
        let day = match.3.flatMap { Int($0) }
        self = match.1 == "at" ? .at(time: time, day: day) : .until(time: time, day: day)
    }

    var mode: Mode {
        switch self {
        case .now: .now
        case .at: .at
        case .until: .until
        }
    }

    var serialized: String {
        switch self {
        case .now: "now"
        case .at(let time, let day): Self.serialize("at", time, day)
        case .until(let time, let day): Self.serialize("until", time, day)
        }
    }

    func label(locale: Locale = .current) -> String {
        let clock = { (time: String) in TimeFormat.clock(time, omitZeroMinutes: true, locale: locale) }
        switch self {
        case .now:
            return String(localized: "search.hours.openNow", locale: locale)
        case .at(let time, nil):
            return String(localized: "search.hours.at \(clock(time))", locale: locale)
        case .until(let time, nil):
            return String(localized: "search.hours.until \(clock(time))", locale: locale)
        case .at(let time, let day?):
            return String(localized: "search.hours.dayAt \(Self.weekdayLabel(day, locale: locale)) \(clock(time))", locale: locale)
        case .until(let time, let day?):
            return String(localized: "search.hours.dayUntil \(Self.weekdayLabel(day, locale: locale)) \(clock(time))", locale: locale)
        }
    }

    /// nil when the place has no schedule to check.
    func matches(_ hours: OpeningHours?, timezone: String?, now: Date = .now, deviceZone: TimeZone = .current) -> Bool? {
        switch self {
        case .now:
            PlaceHours.isOpenNow(hours, timezone: timezone, now: now, deviceZone: deviceZone)
        case .at(let time, let day):
            PlaceHours.isOpenAt(hours, time: time, day: day, timezone: timezone, now: now, deviceZone: deviceZone)
        case .until(let time, let day):
            PlaceHours.isOpenUntil(hours, time: time, day: day, timezone: timezone, now: now, deviceZone: deviceZone)
        }
    }

    func matches(_ place: Place, now: Date = .now) -> Bool? {
        matches(place.openingHours?.value, timezone: place.timezone, now: now)
    }

    /// The locale's short name for `day`, 0 (Sunday) to 6.
    static func weekdayLabel(_ day: Int, locale: Locale = .current) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = locale
        return calendar.shortWeekdaySymbols[((day % 7) + 7) % 7]
    }

    private static func serialize(_ mode: String, _ time: String, _ day: Int?) -> String {
        day.map { "\(mode)@\(time)@\($0)" } ?? "\(mode)@\(time)"
    }
}
