import Foundation

// Port of `web/src/lib/place/place-hours.ts`. The clock and the device's zone are parameters so tests can fix them.

public nonisolated struct OpeningStatus: Equatable, Sendable {
    public enum State: Sendable {
        case open24_7, permanentlyClosed, temporarilyClosed, open, opensLater, closed
    }

    public var isOpen: Bool
    public var state: State
    /// "HH:mm" the current span ends, when open.
    public var closesAt: String?
    /// "HH:mm" the next span begins, when closed and one is known.
    public var opensAt: String?
    /// The day of the next opening (0 = Sunday), when it isn't today.
    public var opensDay: Int?

    public init(isOpen: Bool, state: State, closesAt: String? = nil, opensAt: String? = nil, opensDay: Int? = nil) {
        self.isOpen = isOpen
        self.state = state
        self.closesAt = closesAt
        self.opensAt = opensAt
        self.opensDay = opensDay
    }
}

public nonisolated struct OpeningStatusText: Equatable, Sendable {
    public var text: String
    /// When an open place closes.
    public var detail: String?

    public init(text: String, detail: String? = nil) {
        self.text = text
        self.detail = detail
    }

    /// Text and detail on one line, for surfaces without room for two.
    public var line: String { detail.map { "\(text) · \($0)" } ?? text }
}

public nonisolated struct TimezoneDifference: Equatable, Sendable {
    /// The place's current wall clock, e.g. "3:24 PM".
    public var localTime: String
    /// Short zone name for the place, e.g. "GMT+9".
    public var label: String

    public init(localTime: String, label: String) {
        self.localTime = localTime
        self.label = label
    }
}

public nonisolated enum PlaceHours {
    private static let minutesPerDay = 1440
    private static let minutesPerWeek = minutesPerDay * 7

    /// The weekday (0 = Sunday) and "HH:mm" on the place's clock, or the device's without a zone.
    public static func localDayAndTime(timezone: String?, now: Date = .now, deviceZone: TimeZone = .current) -> (day: Int, time: String) {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timezone.flatMap(TimeZone.init(identifier:)) ?? deviceZone
        let parts = calendar.dateComponents([.weekday, .hour, .minute], from: now)
        return ((parts.weekday ?? 1) - 1, String(format: "%02d:%02d", parts.hour ?? 0, parts.minute ?? 0))
    }

    public static func resolve(_ hours: OpeningHours?, timezone: String?, now: Date = .now, deviceZone: TimeZone = .current) -> OpeningStatus? {
        guard let hours else { return nil }
        if hours.isPermanentlyClosed { return OpeningStatus(isOpen: false, state: .permanentlyClosed) }
        if hours.isTemporarilyClosed { return OpeningStatus(isOpen: false, state: .temporarilyClosed) }
        if hours.isOpen24_7 { return OpeningStatus(isOpen: true, state: .open24_7) }
        guard !hours.regularHours.isEmpty else { return nil }

        let (day, time) = localDayAndTime(timezone: timezone, now: now, deviceZone: deviceZone)
        let nowMinutes = day * minutesPerDay + minutes(time)
        let spans = hours.regularHours.map(weekSpan)

        // Spans are compared as offsets from their own start, so one past midnight or past Saturday still matches.
        for span in spans where forwardDistance(span.start, nowMinutes) < span.duration {
            // Hours written day by day meet at midnight; the place closes when the last span touching this one ends.
            var open = span.duration
            while open < minutesPerWeek, let next = spans.first(where: { $0.start == (span.start + open) % minutesPerWeek }) {
                open += next.duration
            }
            if open >= minutesPerWeek { return OpeningStatus(isOpen: true, state: .open24_7) }
            return OpeningStatus(isOpen: true, state: .open, closesAt: clock((span.start + open) % minutesPerWeek))
        }

        guard let next = spans.min(by: { forwardDistance(nowMinutes, $0.start) < forwardDistance(nowMinutes, $1.start) })
        else { return OpeningStatus(isOpen: false, state: .closed) }
        let opensDay = (next.start / minutesPerDay) % 7
        return OpeningStatus(isOpen: false, state: .opensLater, opensAt: clock(next.start), opensDay: opensDay == day ? nil : opensDay)
    }

    /// nil when there is no schedule to check, so filters pass the place through.
    public static func isOpenNow(_ hours: OpeningHours?, timezone: String?, now: Date = .now, deviceZone: TimeZone = .current) -> Bool? {
        resolve(hours, timezone: timezone, now: now, deviceZone: deviceZone)?.isOpen
    }

    /// Open when the place's clock reads `time` ("HH:mm") on `day` (0 = Sunday), or next reads it when `day` is nil.
    public static func isOpenAt(_ hours: OpeningHours?, time: String, day: Int?, timezone: String?,
                         now: Date = .now, deviceZone: TimeZone = .current) -> Bool? {
        guard let hours else { return nil }
        if let fixed = fixedStatus(hours) { return fixed }
        guard !hours.regularHours.isEmpty else { return nil }
        let day = day ?? nextDay(at: time, timezone: timezone, now: now, deviceZone: deviceZone)
        let at = (day * minutesPerDay + minutes(time)) % minutesPerWeek
        return hours.regularHours.map(weekSpan).contains { forwardDistance($0.start, at) < $0.duration }
    }

    /// Without a `day`: open now and staying open until `time`. With one: hours starting that day run to `time`
    /// or later, a time before opening counting as past midnight.
    public static func isOpenUntil(_ hours: OpeningHours?, time: String, day: Int?, timezone: String?,
                            now: Date = .now, deviceZone: TimeZone = .current) -> Bool? {
        guard let hours else { return nil }
        if let fixed = fixedStatus(hours) { return fixed }
        guard !hours.regularHours.isEmpty else { return nil }
        let spans = hours.regularHours.map(weekSpan)
        let until = minutes(time)

        guard let day else {
            let local = localDayAndTime(timezone: timezone, now: now, deviceZone: deviceZone)
            let nowMinutes = minutes(local.time)
            let wait = (until - nowMinutes + minutesPerDay) % minutesPerDay
            let nowInWeek = local.day * minutesPerDay + nowMinutes
            return spans.contains { span in
                let elapsed = forwardDistance(span.start, nowInWeek)
                return elapsed < span.duration && wait <= span.duration - elapsed
            }
        }

        return spans.contains { span in
            guard span.start / minutesPerDay == day else { return false }
            let sinceOpening = (until - span.start % minutesPerDay + minutesPerDay) % minutesPerDay
            return (sinceOpening == 0 ? minutesPerDay : sinceOpening) <= span.duration
        }
    }

    private static func fixedStatus(_ hours: OpeningHours) -> Bool? {
        if hours.isPermanentlyClosed || hours.isTemporarilyClosed { return false }
        return hours.isOpen24_7 ? true : nil
    }

    /// The day the place's clock next reads `time`: today, or tomorrow once it has passed.
    private static func nextDay(at time: String, timezone: String?, now: Date, deviceZone: TimeZone) -> Int {
        let local = localDayAndTime(timezone: timezone, now: now, deviceZone: deviceZone)
        return minutes(time) >= minutes(local.time) ? local.day : (local.day + 1) % 7
    }

    public static func describe(_ status: OpeningStatus, locale: Locale = .current) -> OpeningStatusText {
        let time = { (time: String) in TimeFormat.clock(time, omitZeroMinutes: true, locale: locale) }
        switch status.state {
        case .permanentlyClosed:
            return OpeningStatusText(text: String(localized: "place.hours.permanentlyClosed", locale: locale))
        case .temporarilyClosed:
            return OpeningStatusText(text: String(localized: "place.hours.temporarilyClosed", locale: locale))
        case .open24_7:
            return OpeningStatusText(text: String(localized: "place.hours.open247", locale: locale))
        case .open:
            return OpeningStatusText(
                text: String(localized: "place.hours.openNow", locale: locale),
                detail: t("place.hours.closesAt", ["time": time(status.closesAt ?? "00:00")])
            )
        case .opensLater:
            let opens = time(status.opensAt ?? "00:00")
            guard let day = status.opensDay else {
                return OpeningStatusText(text: t("place.hours.opensAt", ["time": opens]))
            }
            return OpeningStatusText(text: t("place.hours.opensDay", ["day": dayName(day, locale: locale), "time": opens]))
        case .closed:
            return OpeningStatusText(text: String(localized: "place.hours.closed", locale: locale))
        }
    }

    public static func dayName(_ day: Int, locale: Locale = .current) -> String {
        let key = "place.hours.days." + String(day)
        return String(localized: String.LocalizationValue(key), locale: locale)
    }

    /// The mapper's own expression on one line, for a value that can't be evaluated.
    public static func formatRaw(_ hours: OpeningHours?) -> String {
        var text = (hours?.rawText ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if text.count >= 2, text.hasPrefix("\""), text.hasSuffix("\"") { text = String(text.dropFirst().dropLast()) }
        return text.split(separator: ";")
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
            .joined(separator: " · ")
    }

    /// The place's clock, when its offset differs from the device's. Offsets, not zone names, so neighbours
    /// with different identifiers don't produce a notice.
    public static func timezoneDifference(_ timezone: String?, now: Date = .now, deviceZone: TimeZone = .current,
                                   locale: Locale = .current) -> TimezoneDifference? {
        guard let timezone, let zone = TimeZone(identifier: timezone),
              zone.secondsFromGMT(for: now) != deviceZone.secondsFromGMT(for: now)
        else { return nil }
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = zone
        formatter.setLocalizedDateFormatFromTemplate("jmm")
        let localTime = formatter.string(from: now)
        formatter.dateFormat = "O"
        return TimezoneDifference(localTime: localTime, label: formatter.string(from: now))
    }

    private static func minutes(_ time: String) -> Int {
        let parts = time.split(separator: ":").map { Int($0) ?? 0 }
        return (parts.first ?? 0) * 60 + (parts.count > 1 ? parts[1] : 0)
    }

    /// A span as an absolute position in the week. A close at or before the open runs past midnight.
    private static func weekSpan(_ slot: OpeningTime) -> (start: Int, duration: Int) {
        let open = minutes(slot.open), close = minutes(slot.close)
        return (slot.day * minutesPerDay + open, close > open ? close - open : minutesPerDay - open + close)
    }

    private static func forwardDistance(_ from: Int, _ to: Int) -> Int {
        (to - from + minutesPerWeek) % minutesPerWeek
    }

    private static func clock(_ weekMinutes: Int) -> String {
        let minutes = ((weekMinutes % minutesPerDay) + minutesPerDay) % minutesPerDay
        return String(format: "%02d:%02d", minutes / 60, minutes % 60)
    }
}

public nonisolated enum TimeFormat {
    /// An "HH:mm" time in the locale's short style. `omitZeroMinutes` drops ":00" on a 12-hour clock.
    public static func clock(_ time: String, omitZeroMinutes: Bool = false, locale: Locale = .current) -> String {
        let key = "\(time)|\(omitZeroMinutes)|\(locale.identifier)" as NSString
        if let known = clocks.object(forKey: key) { return known as String }
        let text = format(time, omitZeroMinutes: omitZeroMinutes, locale: locale)
        clocks.setObject(text as NSString, forKey: key)
        return text
    }

    /// Opening hours render a clock per day on every update, and a formatter costs far more than the text.
    private nonisolated(unsafe) static let clocks = NSCache<NSString, NSString>()

    private static func format(_ time: String, omitZeroMinutes: Bool, locale: Locale) -> String {
        let parts = time.split(separator: ":").map { Int($0) ?? 0 }
        let hour = parts.first ?? 0, minute = parts.count > 1 ? parts[1] : 0
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        guard let date = calendar.date(from: DateComponents(year: 2000, month: 1, day: 1, hour: hour % 24, minute: minute))
        else { return time }
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = calendar.timeZone
        let twelveHour = DateFormatter.dateFormat(fromTemplate: "j", options: 0, locale: locale)?.contains("a") ?? false
        formatter.setLocalizedDateFormatFromTemplate(omitZeroMinutes && twelveHour && minute == 0 ? "j" : "jmm")
        return formatter.string(from: date)
    }
}
