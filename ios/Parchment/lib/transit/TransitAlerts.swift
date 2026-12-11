import Foundation
import ParchmentKit

/// The alert rules the app's boards, routes and trips apply on top of the shared ones.
nonisolated extension TransitAlerts {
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
