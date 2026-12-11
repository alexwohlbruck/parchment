import Foundation

/// A line the user rides: on a saved stop or saved trip, or ridden in the last two weeks.
public nonisolated struct WatchedLine: Codable, Hashable, Sendable, Identifiable {
    public var id: String { "\(feedId ?? "")|\(routeId)" }
    public var feedId: String?
    /// Feed-local.
    public var routeId: String
    /// "Blue Line": the route's long name, else its bullet's label.
    public var name: String
    public var bullet: LineBullet

    public init(feedId: String?, routeId: String, name: String, bullet: LineBullet) {
        self.feedId = feedId
        self.routeId = routeId
        self.name = name
        self.bullet = bullet
    }

    /// The line's page, when its feed is known.
    public var path: String? { feedId.map { "/transit/route/\($0)/\(routeId)" } }
}

/// Something wrong on a watched line: the worst alert in effect on it.
public nonisolated struct LineProblem: Codable, Hashable, Sendable, Identifiable {
    public var id: String { line.id }
    public var line: WatchedLine
    /// The effect in a word or two ("Significant delays"), from `place.transit.alerts.effect.*`.
    public var label: String
    /// The agency's own headline.
    public var header: String
    public var severe: Bool

    public init(line: WatchedLine, label: String, header: String, severe: Bool) {
        self.line = line
        self.label = label
        self.header = header
        self.severe = severe
    }
}

/// Line status: silent unless an alert in effect is about a line the user rides; then the worst first.
public nonisolated enum LineStatus {
    /// Lines from boards at the user's saved stops, once each, in bullet order.
    public static func watched(_ boards: [NearbyBoard], bullet: (TransitDeparture.Route, Coordinates) -> LineBullet) -> [WatchedLine] {
        var seen = Set<String>()
        let lines = boards.flatMap { board in
            board.departures.compactMap { dep -> WatchedLine? in
                let line = WatchedLine(feedId: board.stop.feedId, routeId: dep.route.id,
                                       name: dep.route.longName?.nilIfEmpty ?? "",
                                       bullet: bullet(dep.route, Coordinates(lat: board.stop.lat, lng: board.stop.lng)))
                guard seen.insert(line.id).inserted else { return nil }
                return line
            }
        }
        return named(lines)
    }

    /// The saved stops' and trips' lines with those ridden lately, once each.
    public static func watched(_ saved: [WatchedLine], ridden: [WatchedLine]) -> [WatchedLine] {
        var seen = Set<String>()
        return named((saved + ridden).filter { seen.insert($0.id).inserted })
    }

    /// A line without a long name goes by its bullet.
    public static func named(_ lines: [WatchedLine]) -> [WatchedLine] {
        TransitBullets.order(lines.map { line in
            var line = line
            if line.name.isEmpty { line.name = line.bullet.label }
            return line
        }) { TransitBullets.Route(label: $0.bullet.label, color: $0.bullet.color, id: $0.routeId) }
    }

    /// The watched lines with a warning or worse in effect, worst first; an alert from another feed doesn't count.
    public static func problems(_ lines: [WatchedLine], alerts: [ServiceAlert], now: Date) -> [LineProblem] {
        let live = alerts.filter { TransitAlerts.isInEffect($0, now: now) && TransitAlerts.tone($0) != .info }
        return lines.compactMap { line -> LineProblem? in
            let own = live.filter { alert in alert.feedId == nil || line.feedId == nil || alert.feedId == line.feedId }
            guard let worst = TransitAlerts.worst(TransitAlerts.alerts(own, routeId: line.routeId).filter { alert in
                alert.informedEntities.contains { $0.routeId == line.routeId }
            }) else { return nil }
            return LineProblem(line: line, label: TransitAlerts.label(worst), header: worst.header, severe: TransitAlerts.tone(worst) == .severe)
        }
        .stableSorted(by: { $0.severe && !$1.severe })
    }

    /// The questions to ask the alert feed: one per feed, its watched routes.
    public static func queries(_ lines: [WatchedLine]) -> [AlertQuery] {
        Dictionary(grouping: lines, by: { $0.feedId ?? "" })
            .sorted { $0.key < $1.key }
            .map { AlertQuery(feedId: $0.key.nilIfEmpty, routeIds: $0.value.map(\.routeId)) }
    }
}
