import Foundation
import ParchmentKit

/// What a stop, route or trip asks the alert feed about (`alert-query.ts`). Ids are feed-local.
nonisolated struct AlertQuery: Equatable, Sendable {
    var feedId: String?
    var routeIds: [String] = []
    var stopIds: [String] = []
    var tripIds: [String] = []
    var includeUpcoming = false

    /// The same question hits the same cache slot whatever order its ids came in.
    var key: String {
        let list = { (ids: [String]) in ids.sorted().joined(separator: ",") }
        return [feedId ?? "", list(routeIds), list(stopIds), list(tripIds), includeUpcoming ? "u" : ""].joined(separator: "|")
    }

    var isEmpty: Bool { routeIds.isEmpty && stopIds.isEmpty && tripIds.isEmpty }
}

/// `transit-alerts.ts` and `alert-service-overrides.ts`: how bad an alert is, when it bites, and what it says about
/// the runs on a board.
nonisolated enum TransitAlerts {
    enum Tone: Sendable { case severe, warning, info }

    private static let severityRank = ["SEVERE": 3, "WARNING": 2, "INFO": 1]
    private static let effectRank = [
        "NO_SERVICE": 3, "SIGNIFICANT_DELAYS": 2, "REDUCED_SERVICE": 2, "DETOUR": 2, "STOP_MOVED": 2,
        "MODIFIED_SERVICE": 1, "ACCESSIBILITY_ISSUE": 1, "ADDITIONAL_SERVICE": 1,
    ]
    private static let labelledEffects: Set<String> = [
        "NO_SERVICE", "REDUCED_SERVICE", "SIGNIFICANT_DELAYS", "DETOUR", "ADDITIONAL_SERVICE", "MODIFIED_SERVICE",
        "STOP_MOVED", "ACCESSIBILITY_ISSUE",
    ]
    private static let skipEffects: Set<String> = ["NO_SERVICE", "DETOUR"]
    private static let serveEffects: Set<String> = ["MODIFIED_SERVICE", "ADDITIONAL_SERVICE"]

    /// The feed's severity, else what the effect implies.
    static func rank(_ alert: ServiceAlert) -> Int {
        let rated = severityRank[alert.severity] ?? 0
        return rated > 0 ? rated : effectRank[alert.effect] ?? 0
    }

    static func tone(_ alert: ServiceAlert) -> Tone {
        switch rank(alert) {
        case 3...: .severe
        case 2: .warning
        default: .info
        }
    }

    static func worst(_ alerts: [ServiceAlert]) -> ServiceAlert? {
        alerts.reduce(nil) { worst, alert in worst.map { rank(alert) > rank($0) ? alert : $0 } ?? alert }
    }

    /// The `place.transit.alerts.effect.*` word, or nil when the feed names neither a useful effect nor a severity.
    static func effectKey(_ alert: ServiceAlert) -> String? {
        if labelledEffects.contains(alert.effect) { return alert.effect }
        if alert.severity == "SEVERE" || alert.severity == "WARNING" { return alert.severity }
        return nil
    }

    static func label(_ alert: ServiceAlert) -> String {
        effectKey(alert).map { t("place.transit.alerts.effect.\($0)") } ?? t("place.transit.alerts.title")
    }

    private struct Period { var start: Date?; var end: Date? }

    private static func periods(_ alert: ServiceAlert) -> [Period] {
        alert.activePeriods.map { Period(start: $0.start.flatMap(ISODate.parse), end: $0.end.flatMap(ISODate.parse)) }
    }

    private static func contains(_ p: Period, _ now: Date) -> Bool {
        (p.start.map { $0 <= now } ?? true) && (p.end.map { $0 >= now } ?? true)
    }

    /// Judged period by period; none at all is "until further notice".
    static func isInEffect(_ alert: ServiceAlert, now: Date) -> Bool {
        let all = periods(alert)
        return all.isEmpty || all.contains { contains($0, now) }
    }

    static func isUpcoming(_ alert: ServiceAlert, now: Date) -> Bool {
        !isInEffect(alert, now: now) && periods(alert).contains { $0.start.map { $0 > now } ?? false }
    }

    static func nextStart(_ alert: ServiceAlert, now: Date) -> Date? {
        periods(alert).compactMap(\.start).filter { $0 > now }.min()
    }

    static func currentEnd(_ alert: ServiceAlert, now: Date) -> Date? {
        periods(alert).filter { contains($0, now) }.compactMap(\.end).min()
    }

    static func start(_ alert: ServiceAlert) -> Date? { periods(alert).compactMap(\.start).min() }
    static func end(_ alert: ServiceAlert) -> Date? { periods(alert).compactMap(\.end).max() }

    /// In effect first, by rank then newest posted; then upcoming, soonest first then rank.
    static func sortedByRelevance(_ alerts: [ServiceAlert], now: Date) -> [ServiceAlert] {
        let posted = { (a: ServiceAlert) in a.postedAt.flatMap(ISODate.parse) ?? start(a) ?? .distantPast }
        let starts = { (a: ServiceAlert) in nextStart(a, now: now) ?? .distantFuture }
        return alerts.enumerated().sorted { lhs, rhs in
            let a = lhs.element, b = rhs.element
            let liveA = isInEffect(a, now: now), liveB = isInEffect(b, now: now)
            if liveA != liveB { return liveA }
            if liveA {
                if rank(a) != rank(b) { return rank(a) > rank(b) }
                if posted(a) != posted(b) { return posted(a) > posted(b) }
            } else {
                if starts(a) != starts(b) { return starts(a) < starts(b) }
                if rank(a) != rank(b) { return rank(a) > rank(b) }
            }
            return lhs.offset < rhs.offset
        }.map(\.element)
    }

    /// The alerts informing one thing, checked only on the dimensions asked about; an entity naming none applies.
    static func alerts(_ alerts: [ServiceAlert], routeId: String? = nil, stopId: String? = nil, tripId: String? = nil) -> [ServiceAlert] {
        guard routeId != nil || stopId != nil || tripId != nil else { return alerts }
        return alerts.filter { alert in
            alert.informedEntities.contains { entity in
                let dimensions = [(entity.routeId, routeId), (entity.stopId, stopId), (entity.tripId, tripId)]
                if dimensions.allSatisfy({ $0.0 == nil }) { return true }
                var checked = 0
                for (named, asked) in dimensions {
                    guard let named, let asked else { continue }
                    if named != asked { return false }
                    checked += 1
                }
                return checked > 0
            }
        }
    }

    /// `alertServiceOverrides`: the stops one line's in-effect alerts say it serves or skips. Only an entity naming both
    /// the line and a stop counts.
    static func serviceOverrides(_ alerts: [ServiceAlert], routeId: String) -> ServedStops.Overrides {
        var overrides = ServedStops.Overrides()
        for alert in alerts {
            let serves = serveEffects.contains(alert.effect)
            guard serves || skipEffects.contains(alert.effect) else { continue }
            for entity in alert.informedEntities where entity.routeId == routeId {
                guard let stop = entity.stopId else { continue }
                if serves { overrides.serves.insert(stop) } else { overrides.skips.insert(stop) }
            }
        }
        return overrides
    }

    /// `alertStopSkips`: every (stop, route) the in-effect skip alerts name.
    static func stopSkips(_ alerts: [ServiceAlert]) -> [String: Set<String>] {
        var skips: [String: Set<String>] = [:]
        for alert in alerts where skipEffects.contains(alert.effect) {
            for entity in alert.informedEntities {
                guard let route = entity.routeId, let stop = entity.stopId else { continue }
                skips[stop, default: []].insert(route)
            }
        }
        return skips
    }

    /// `filterSkippedDepartures`: runs a skip alert disowns, each judged at its own time against the alert's window.
    static func withoutSkipped(_ departures: [TransitDeparture], alerts: [ServiceAlert], stopIds: [String?]) -> [TransitDeparture] {
        let ids = Set(stopIds.compactMap { $0 })
        let skips = alerts.filter { alert in
            skipEffects.contains(alert.effect)
                && alert.informedEntities.contains { $0.routeId != nil && $0.stopId.map(ids.contains) == true }
        }
        guard !ids.isEmpty, !skips.isEmpty else { return departures }
        return departures.filter { dep in
            guard let at = (dep.departureAt ?? dep.arrivalAt).flatMap(ISODate.parse) else { return true }
            return !skips.contains { alert in
                isInEffect(alert, now: at)
                    && alert.informedEntities.contains { $0.routeId == dep.route.id && $0.stopId.map(ids.contains) == true }
            }
        }
    }

    /// `splitFeedId`: a planner id's feed and the feed-local part.
    static func splitFeedId(_ id: String) -> (feedId: String, localId: String) {
        guard let sep = id.firstIndex(of: "_") else { return ("", id) }
        return (String(id[..<sep]), String(id[id.index(after: sep)...]))
    }

    /// `alertQueryForSegment`: a ride in the terms the alert feed is keyed by, interchangeable lines included.
    static func legQuery(_ segment: TimelineSegment) -> AlertQuery? {
        let td = segment.transitDetails
        guard let routeId = td?["route"]?["id"]?.stringValue else { return nil }
        let (feedId, localId) = splitFeedId(routeId)
        guard !feedId.isEmpty else { return nil }
        let local = { (id: String?) in id.map { splitFeedId($0).localId } }
        let unique = { (ids: [String]) in ids.reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } } }
        let routes = [localId] + (td?["routeOptions"]?.arrayValue ?? []).compactMap { local($0["id"]?.stringValue) }
        let stops = ([td?["departureStop"]?["id"]?.stringValue] + (td?["stops"]?.arrayValue ?? []).map { $0["id"]?.stringValue }
            + [td?["arrivalStop"]?["id"]?.stringValue]).compactMap(local)
        return AlertQuery(feedId: feedId, routeIds: unique(routes), stopIds: unique(stops),
                          tripIds: [local(td?["trip"]?["id"]?.stringValue)].compactMap { $0 })
    }

    /// `withRouteDetours`: a leg's alerts, then the line's detours not already among them.
    static func withRouteDetours(_ leg: [ServiceAlert], _ route: [ServiceAlert]) -> [ServiceAlert] {
        let seen = Set(leg.map(\.id))
        return leg + route.filter { $0.effect == "DETOUR" && !seen.contains($0.id) }
    }

    /// When an alert bites, in a chip's few words: the end of what's in effect only when within the hour; for
    /// scheduled work the start time today, "Tomorrow", a weekday within the week, else month and day.
    static func when(_ alert: ServiceAlert, now: Date, calendar: Calendar = .current, locale: Locale = .current) -> String? {
        let base = Date.FormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone)
        let clock = { (date: Date) in date.formatted(base.hour().minute()) }
        if isInEffect(alert, now: now) {
            guard let ends = currentEnd(alert, now: now), ends.timeIntervalSince(now) < 3600 else { return nil }
            return t("place.transit.alerts.untilTime", ["time": clock(ends)])
        }
        guard let start = nextStart(alert, now: now) else { return nil }
        let days = calendar.dateComponents([.day], from: calendar.startOfDay(for: now), to: calendar.startOfDay(for: start)).day ?? 0
        if days == 0 { return clock(start) }
        if days == 1 { return t("place.transit.alerts.tomorrow") }
        return start.formatted(days < 7 ? base.weekday(.abbreviated) : base.month(.abbreviated).day())
    }

    /// The card's footnote: posted, else starts, in effect since or until.
    static func timing(_ alert: ServiceAlert, now: Date, calendar: Calendar = .current, locale: Locale = .current) -> String? {
        let format = { (date: Date) -> String in
            let sameYear = calendar.component(.year, from: date) == calendar.component(.year, from: now)
            var style = Date.FormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone).month(.abbreviated).day().hour().minute()
            if !sameYear { style = style.year() }
            return date.formatted(style)
        }
        if let posted = alert.postedAt.flatMap(ISODate.parse) { return t("place.transit.alerts.postedAt", ["date": format(posted)]) }
        if let start = start(alert) {
            return start > now ? t("place.transit.alerts.startsAt", ["date": format(start)])
                : t("place.transit.alerts.inEffectSince", ["date": format(start)])
        }
        return end(alert).map { t("place.transit.alerts.until", ["date": format($0)]) }
    }
}
