import Foundation

/// What a stop, route or trip asks the alert feed about (`alert-query.ts`). Ids are feed-local.
public nonisolated struct AlertQuery: Equatable, Sendable {
    public var feedId: String?
    public var routeIds: [String] = []
    public var stopIds: [String] = []
    public var tripIds: [String] = []
    public var includeUpcoming = false

    public init(feedId: String? = nil, routeIds: [String] = [], stopIds: [String] = [], tripIds: [String] = [], includeUpcoming: Bool = false) {
        self.feedId = feedId
        self.routeIds = routeIds
        self.stopIds = stopIds
        self.tripIds = tripIds
        self.includeUpcoming = includeUpcoming
    }

    /// The same question hits the same cache slot whatever order its ids came in.
    public var key: String {
        let list = { (ids: [String]) in ids.sorted().joined(separator: ",") }
        return [feedId ?? "", list(routeIds), list(stopIds), list(tripIds), includeUpcoming ? "u" : ""].joined(separator: "|")
    }

    public var isEmpty: Bool { routeIds.isEmpty && stopIds.isEmpty && tripIds.isEmpty }
}

/// `transit-alerts.ts` and `alert-service-overrides.ts`: how bad an alert is, when it bites, and what it says about
/// the runs on a board.
public nonisolated enum TransitAlerts {
    public enum Tone: Sendable { case severe, warning, info }

    private static let severityRank = ["SEVERE": 3, "WARNING": 2, "INFO": 1]
    private static let effectRank = [
        "NO_SERVICE": 3, "SIGNIFICANT_DELAYS": 2, "REDUCED_SERVICE": 2, "DETOUR": 2, "STOP_MOVED": 2,
        "MODIFIED_SERVICE": 1, "ACCESSIBILITY_ISSUE": 1, "ADDITIONAL_SERVICE": 1,
    ]
    private static let labelledEffects: Set<String> = [
        "NO_SERVICE", "REDUCED_SERVICE", "SIGNIFICANT_DELAYS", "DETOUR", "ADDITIONAL_SERVICE", "MODIFIED_SERVICE",
        "STOP_MOVED", "ACCESSIBILITY_ISSUE",
    ]
    public static let skipEffects: Set<String> = ["NO_SERVICE", "DETOUR"]
    public static let serveEffects: Set<String> = ["MODIFIED_SERVICE", "ADDITIONAL_SERVICE"]

    /// The feed's severity, else what the effect implies.
    public static func rank(_ alert: ServiceAlert) -> Int {
        let rated = severityRank[alert.severity] ?? 0
        return rated > 0 ? rated : effectRank[alert.effect] ?? 0
    }

    public static func tone(_ alert: ServiceAlert) -> Tone {
        switch rank(alert) {
        case 3...: .severe
        case 2: .warning
        default: .info
        }
    }

    public static func worst(_ alerts: [ServiceAlert]) -> ServiceAlert? {
        alerts.reduce(nil) { worst, alert in worst.map { rank(alert) > rank($0) ? alert : $0 } ?? alert }
    }

    /// The `place.transit.alerts.effect.*` word, or nil when the feed names neither a useful effect nor a severity.
    public static func effectKey(_ alert: ServiceAlert) -> String? {
        if labelledEffects.contains(alert.effect) { return alert.effect }
        if alert.severity == "SEVERE" || alert.severity == "WARNING" { return alert.severity }
        return nil
    }

    public static func label(_ alert: ServiceAlert) -> String {
        effectKey(alert).map { t("place.transit.alerts.effect.\($0)") } ?? t("place.transit.alerts.title")
    }

    public struct Period: Sendable { public var start: Date?; public var end: Date? }

    public static func periods(_ alert: ServiceAlert) -> [Period] {
        alert.activePeriods.map { Period(start: $0.start.flatMap(ISODate.parse), end: $0.end.flatMap(ISODate.parse)) }
    }

    public static func contains(_ p: Period, _ now: Date) -> Bool {
        (p.start.map { $0 <= now } ?? true) && (p.end.map { $0 >= now } ?? true)
    }

    /// Judged period by period; none at all is "until further notice".
    public static func isInEffect(_ alert: ServiceAlert, now: Date) -> Bool {
        let all = periods(alert)
        return all.isEmpty || all.contains { contains($0, now) }
    }

    public static func isUpcoming(_ alert: ServiceAlert, now: Date) -> Bool {
        !isInEffect(alert, now: now) && periods(alert).contains { $0.start.map { $0 > now } ?? false }
    }

    public static func nextStart(_ alert: ServiceAlert, now: Date) -> Date? {
        periods(alert).compactMap(\.start).filter { $0 > now }.min()
    }

    public static func currentEnd(_ alert: ServiceAlert, now: Date) -> Date? {
        periods(alert).filter { contains($0, now) }.compactMap(\.end).min()
    }

    public static func start(_ alert: ServiceAlert) -> Date? { periods(alert).compactMap(\.start).min() }
    public static func end(_ alert: ServiceAlert) -> Date? { periods(alert).compactMap(\.end).max() }

    /// In effect first, by rank then newest posted; then upcoming, soonest first then rank.
    public static func sortedByRelevance(_ alerts: [ServiceAlert], now: Date) -> [ServiceAlert] {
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
    public static func alerts(_ alerts: [ServiceAlert], routeId: String? = nil, stopId: String? = nil, tripId: String? = nil) -> [ServiceAlert] {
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
}
