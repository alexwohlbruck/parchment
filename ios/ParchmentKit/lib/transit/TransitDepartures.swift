import Foundation

/// `transit-departures.ts` and `departure-time.ts`: a stop's board grouped into route, direction and next runs.
public nonisolated enum TransitDepartures {
    /// A run as the board shows it, with the label of a new day on the first run of that day.
    public struct BoardDeparture: Equatable, Sendable {
        public var departure: TransitDeparture
        public var dayLabel: String?

        public init(departure: TransitDeparture, dayLabel: String? = nil) {
            self.departure = departure
            self.dayLabel = dayLabel
        }
    }

    public struct Direction: Equatable, Sendable {
        /// The direction as its platform is signed, else the headsign.
        public var headsign: String
        public var departures: [BoardDeparture]
        public var hasRealtime: Bool

        public init(headsign: String, departures: [BoardDeparture], hasRealtime: Bool) {
            self.headsign = headsign
            self.departures = departures
            self.hasRealtime = hasRealtime
        }
    }

    public struct RouteGroup: Equatable, Sendable {
        public var routeKey: String
        public var route: TransitDeparture.Route
        public var directions: [Direction]

        public init(routeKey: String, route: TransitDeparture.Route, directions: [Direction]) {
            self.routeKey = routeKey
            self.route = route
            self.directions = directions
        }
    }

    public struct DayLabels: Sendable {
        public var tonight: String
        public var tomorrow: String

        public init(tonight: String, tomorrow: String) {
            self.tonight = tonight
            self.tomorrow = tomorrow
        }
    }

    /// Runs more than a minute past are gone.
    private static let staleAfterMinutes = -1
    /// Past this a countdown gives way to the clock time.
    public static let countdownMaxMinutes = 120
    /// A run this many seconds off its timetable is worth a word.
    public static let delayNoticeSeconds = 60.0

    /// When the run leaves: the absolute timestamp, else the bare time read as today, or tomorrow once past.
    public static func departureDate(_ dep: TransitDeparture, now: Date, calendar: Calendar = .current) -> Date? {
        if let absolute = dep.departureAt ?? dep.arrivalAt, let date = ISODate.parse(absolute) { return date }
        guard let text = dep.departureTime ?? dep.arrivalTime else { return nil }
        // Current feeds send an ISO instant here; older ones a bare GTFS clock time.
        if text.contains("T"), let date = ISODate.parse(text) { return date }
        let parts = text.split(separator: ":").compactMap { Int($0) }
        guard parts.count >= 2,
              let today = calendar.date(bySettingHour: parts[0] % 24, minute: parts[1], second: parts.count > 2 ? parts[2] : 0, of: now)
        else { return nil }
        return today < now.addingTimeInterval(-59) ? calendar.date(byAdding: .day, value: 1, to: today) : today
    }

    /// Whole minutes until the run, truncated toward zero; nil when unknown.
    public static func minutesUntil(_ dep: TransitDeparture, now: Date) -> Int? {
        departureDate(dep, now: now).map { Int($0.timeIntervalSince(now) / 60) }
    }

    private static func zone(_ identifier: String?) -> TimeZone {
        identifier.flatMap(TimeZone.init(identifier:)) ?? .current
    }

    private static func localDate(_ date: Date, zone: TimeZone) -> DateComponents {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        return calendar.dateComponents([.year, .month, .day], from: date)
    }

    private static func daysBetween(_ from: DateComponents, _ to: DateComponents) -> Int {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        guard let a = calendar.date(from: from), let b = calendar.date(from: to) else { return 0 }
        return Int((b.timeIntervalSince(a) / 86_400).rounded())
    }

    /// How a run on a later calendar day than today, in the stop's zone, is introduced: "Tonight" while it's still on
    /// today's service, "Tomorrow", a weekday within the week, else month and day. Nil for today.
    public static func dayLabel(_ dep: TransitDeparture, now: Date, labels: DayLabels, locale: Locale = .current) -> String? {
        guard let absolute = dep.departureAt ?? dep.departureTime, let at = ISODate.parse(absolute) else { return nil }
        let zone = zone(dep.timezone)
        let today = localDate(now, zone: zone)
        let day = localDate(at, zone: zone)
        guard day != today else { return nil }
        let days = daysBetween(today, day)
        if days == 1 {
            let serviceToday = String(format: "%04d-%02d-%02d", today.year ?? 0, today.month ?? 0, today.day ?? 0)
            return dep.serviceDate == serviceToday ? labels.tonight : labels.tomorrow
        }
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = zone
        formatter.setLocalizedDateFormatFromTemplate(days > 1 && days < 7 ? "EEE" : "MMMd")
        return formatter.string(from: at)
    }

    private static func withDayLabels(_ departures: [TransitDeparture], now: Date, labels: DayLabels?) -> [BoardDeparture] {
        guard let labels else { return departures.map { BoardDeparture(departure: $0) } }
        var previous: String?
        return departures.map { dep in
            let label = dayLabel(dep, now: now, labels: labels)
            defer { previous = label }
            return BoardDeparture(departure: dep, dayLabel: label != nil && label != previous ? label : nil)
        }
    }

    /// Whether the feed names each train rather than each line, as Metro-North's New Haven line runs as 1404, 1504…
    private static func namesTrains(_ routes: [TransitDeparture.Route]) -> Bool {
        Dictionary(grouping: routes, by: \.id).values.contains { $0.count > 1 }
    }

    /// `groupDepartures`: routes in bullet order, or by next departure where the feed names trains; directions in board
    /// order; runs soonest first with unknown times last.
    public static func group(_ departures: [TransitDeparture], now: Date, unknownDirection: String, limit: Int? = nil,
                      dayLabels: DayLabels? = nil) -> [RouteGroup] {
        var routeOrder: [String] = []
        var routes: [String: TransitDeparture.Route] = [:]
        var directionOrder: [String: [String]] = [:]
        var byDirection: [String: [String: [TransitDeparture]]] = [:]
        for dep in departures {
            if let minutes = minutesUntil(dep, now: now), minutes < staleAfterMinutes { continue }
            let key = dep.route.shortName?.nilIfEmpty ?? dep.route.longName?.nilIfEmpty ?? dep.route.id
            let headsign = dep.directionLabel?.nilIfEmpty ?? dep.headsign?.nilIfEmpty ?? dep.direction?.nilIfEmpty ?? unknownDirection
            if routes[key] == nil {
                routes[key] = dep.route
                routeOrder.append(key)
            }
            if byDirection[key]?[headsign] == nil { directionOrder[key, default: []].append(headsign) }
            byDirection[key, default: [:]][headsign, default: []].append(dep)
        }
        let sooner = { (x: Int?, y: Int?) -> Bool in
            switch (x, y) {
            case let (x?, y?): x < y
            case (_?, nil): true
            default: false
            }
        }
        let soonest = { (a: TransitDeparture, b: TransitDeparture) in sooner(minutesUntil(a, now: now), minutesUntil(b, now: now)) }
        let bulletOrder = TransitBullets.order(routeOrder) { key in
            let route = routes[key]!
            return TransitBullets.Route(label: route.shortName?.nilIfEmpty ?? route.longName ?? "", color: route.color, id: route.id)
        }
        let next = { (key: String) in byDirection[key]?.values.joined().compactMap { minutesUntil($0, now: now) }.min() }
        let ordered = namesTrains(Array(routes.values)) ? bulletOrder.stableSorted { sooner(next($0), next($1)) } : bulletOrder
        return ordered.map { key in
            RouteGroup(routeKey: key, route: routes[key]!, directions: (directionOrder[key] ?? []).map { headsign in
                let sorted = (byDirection[key]?[headsign] ?? []).stableSorted(by: soonest)
                let visible = limit.map { Array(sorted.prefix($0)) } ?? sorted
                return Direction(headsign: headsign, departures: withDayLabels(visible, now: now, labels: dayLabels),
                                 hasRealtime: sorted.contains { $0.realTime == true })
            })
        }
    }

    /// The clock time, in the locale's short style.
    public static func clockTime(_ dep: TransitDeparture, now: Date, locale: Locale = .current) -> String {
        guard let date = departureDate(dep, now: now) else { return "--" }
        return date.formatted(Date.FormatStyle(date: .omitted, time: .shortened).locale(locale))
    }

    /// How long until the run leaves, as a rider reads it: the day and time past today, "Now", minutes, hours, then the
    /// clock time.
    public static func countdown(_ dep: BoardDeparture, now: Date, locale: Locale = .current) -> String {
        guard let minutes = minutesUntil(dep.departure, now: now) else { return "" }
        if let day = dep.dayLabel { return "\(day) \(clockTime(dep.departure, now: now, locale: locale))" }
        return countdown(minutes: minutes) ?? clockTime(dep.departure, now: now, locale: locale)
    }

    /// "Now", minutes, then hours and minutes; nil once the clock time reads better.
    public static func countdown(minutes: Int) -> String? {
        if minutes <= 0 { return t("place.transit.now") }
        if minutes < 60 { return t("directions.departure.minutes", ["n": minutes]) }
        guard minutes < countdownMaxMinutes else { return nil }
        let h = minutes / 60, m = minutes % 60
        return m > 0 ? t("directions.departure.hoursMinutes", ["h": h, "m": m]) : t("directions.departure.hours", ["h": h])
    }

    /// Within a minute: drawn as leaving now.
    public static func isSoon(_ dep: TransitDeparture?, now: Date) -> Bool {
        dep.flatMap { minutesUntil($0, now: now) }.map { $0 <= 1 } ?? false
    }

    /// "4 min late" / "2 min early", or nil while the run keeps close to its timetable.
    public static func delayPhrase(_ delay: Double?) -> String? {
        guard let delay, abs(delay) >= delayNoticeSeconds else { return nil }
        let n = Int((abs(delay) / 60).rounded())
        return t(delay > 0 ? "directions.departure.late" : "directions.departure.early", ["n": n])
    }

    /// Every direction's next run falls on a later day: the stop is shut for the night.
    public static func isClosedForToday(_ groups: [RouteGroup]) -> Bool {
        !groups.isEmpty && groups.allSatisfy { $0.directions.allSatisfy { $0.departures.first?.dayLabel != nil } }
    }
}
