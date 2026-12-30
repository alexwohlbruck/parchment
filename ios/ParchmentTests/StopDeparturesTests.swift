import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private func iso(_ date: Date) -> String { ISODate.format(date) }

private func run(_ route: String = "r-T", short: String? = "T", at: Date? = nil, headsign: String? = "Roosevelt Island",
                 direction: String? = nil, realTime: Bool = false, serviceDate: String? = nil,
                 timezone: String? = "America/New_York", color: String? = nil) -> TransitDeparture {
    TransitDeparture(route: .init(id: route, shortName: short, color: color), departureAt: at.map(iso), serviceDate: serviceDate,
                     timezone: timezone, realTime: realTime, headsign: headsign, directionLabel: direction)
}

/// `transit-departures.test.ts`.
struct TransitDeparturesTests {
    private let now = Date(timeIntervalSince1970: 1_786_665_600) // 2026-08-14T00:00:00Z, 20:00 in New York
    private func minutes(_ n: Double) -> Date { now.addingTimeInterval(n * 60) }

    private func group(_ runs: [TransitDeparture], limit: Int? = nil, labels: Bool = false, at: Date? = nil) -> [TransitDepartures.RouteGroup] {
        TransitDepartures.group(runs, now: at ?? now, unknownDirection: "Unknown direction", limit: limit,
                                dayLabels: labels ? .init(tonight: "Tonight", tomorrow: "Tomorrow") : nil)
    }

    @Test func groupsByRouteThenDirection() {
        let groups = group([run("a", short: "A", at: minutes(3), headsign: "North"), run("a", short: "A", at: minutes(5), headsign: "South"),
                            run("b", short: "B", at: minutes(1), headsign: "North")])
        #expect(group([]).isEmpty)
        #expect(groups.map(\.routeKey) == ["A", "B"])
        #expect(groups[0].directions.map(\.headsign) == ["North", "South"])
    }

    @Test func signedDirectionWinsAndUnknownFallsBack() {
        #expect(group([run(at: minutes(2), headsign: "Coney Island", direction: "Downtown")])[0].directions[0].headsign == "Downtown")
        #expect(group([run(at: minutes(2), headsign: nil)])[0].directions[0].headsign == "Unknown direction")
    }

    @Test func dropsRunsMoreThanAMinutePast() {
        #expect(group([run(at: minutes(-2))]).isEmpty)
        #expect(group([run(at: minutes(-0.5))]).count == 1)
    }

    @Test func soonestFirstUnknownLast() {
        let runs = [run(at: nil), run(at: minutes(20)), run(at: minutes(4)), run(at: minutes(60 * 24 * 9))]
        let times = group(runs)[0].directions[0].departures.map { $0.departure.departureAt }
        #expect(times == [iso(minutes(4)), iso(minutes(20)), iso(minutes(60 * 24 * 9)), nil])
    }

    @Test func limitKeepsRealtimeFromEveryRun() {
        let runs = [run(at: minutes(1)), run(at: minutes(2)), run(at: minutes(3), realTime: true)]
        let direction = group(runs, limit: 2)[0].directions[0]
        #expect(direction.departures.count == 2)
        #expect(direction.hasRealtime)
    }

    @Test func routeKeyAndBulletOrder() {
        var long = run("x", short: nil, at: minutes(1))
        long.route.longName = "Shuttle"
        #expect(group([long])[0].routeKey == "Shuttle")
        #expect(group([run("only-id", short: nil, at: minutes(1))])[0].routeKey == "only-id")
        let order = group([run("1", short: "1", at: minutes(1), color: "D82233"), run("a", short: "A", at: minutes(9), color: "0062CF")])
        #expect(order.map(\.routeKey) == ["A", "1"])
    }

    @Test func namedTrainsListByDeparture() {
        let board = group([run("3", short: "1504", at: minutes(21), color: "EE0034"), run("1", short: "703", at: minutes(7), color: "EE0034"),
                           run("3", short: "1306", at: minutes(28), color: "EE0034"), run("3", short: "1404", at: minutes(0), color: "EE0034"),
                           run("2", short: "501", at: minutes(10), color: "EE0034")])
        #expect(board.map(\.routeKey) == ["1404", "703", "501", "1504", "1306"])
    }

    private func labels(_ runs: [TransitDeparture]) -> [String?] {
        group(runs, labels: true)[0].directions[0].departures.map(\.dayLabel)
    }

    private func utc(_ text: String) -> Date { ISODate.parse(text)! }

    @Test func dayLabels() {
        #expect(labels([run(at: utc("2026-08-14T00:30:00Z")), run(at: utc("2026-08-14T02:00:00Z"))]) == [nil, nil])
        #expect(labels([run(at: utc("2026-08-14T05:45:00Z"), serviceDate: "2026-08-13")]) == ["Tonight"])
        #expect(labels([run(at: utc("2026-08-14T10:00:00Z"), serviceDate: "2026-08-14")]) == ["Tomorrow"])
        #expect(labels([run(at: utc("2026-08-14T05:45:00Z"), serviceDate: "2026-08-13"),
                        run(at: utc("2026-08-14T10:00:00Z"), serviceDate: "2026-08-14")]) == ["Tonight", "Tomorrow"])
        #expect(labels([run(at: utc("2026-08-14T10:00:00Z"), serviceDate: "2026-08-14"),
                        run(at: utc("2026-08-14T10:15:00Z"), serviceDate: "2026-08-14")]) == ["Tomorrow", nil])
        #expect(labels([run(at: utc("2026-08-14T03:00:00Z"))]) == [nil])
        #expect(group([run(at: utc("2026-08-16T16:00:00Z"))])[0].directions[0].departures[0].dayLabel == nil)
    }

    @Test func weekdayFurtherOut() {
        let dep = run(at: utc("2026-08-16T16:00:00Z"))
        #expect(TransitDepartures.dayLabel(dep, now: now, labels: .init(tonight: "Tonight", tomorrow: "Tomorrow"),
                                           locale: Locale(identifier: "en_US")) == "Sun")
    }

    @Test func countdown() {
        let at = { (m: Double) in TransitDepartures.BoardDeparture(departure: run(at: self.minutes(m))) }
        #expect(TransitDepartures.countdown(at(0.5), now: now) == "Now")
        #expect(TransitDepartures.countdown(at(7.9), now: now) == "7 min")
        #expect(TransitDepartures.countdown(at(65), now: now) == "1h 5m")
        #expect(TransitDepartures.countdown(at(60), now: now) == "1h")
        let us = Locale(identifier: "en_US")
        #expect(TransitDepartures.countdown(at(180), now: now, locale: us) == TransitDepartures.clockTime(at(180).departure, now: now, locale: us))
        #expect(TransitDepartures.countdown(.init(departure: run(at: nil)), now: now).isEmpty)
        let tomorrow = TransitDepartures.BoardDeparture(departure: run(at: minutes(600)), dayLabel: "Tomorrow")
        #expect(TransitDepartures.countdown(tomorrow, now: now, locale: us).hasPrefix("Tomorrow "))
    }

    @Test func anInstantInTheDepartureTimeIsTakenAsIs() {
        var dep = run(at: nil)
        dep.departureTime = "2026-12-12T06:47:00Z"
        #expect(TransitDepartures.departureDate(dep, now: now) == utc("2026-12-12T06:47:00Z"))
    }

    @Test func bareTimeIsTodayOrTomorrow() {
        var dep = run(at: nil)
        dep.departureTime = "20:10:00"
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "America/New_York")!
        let date = TransitDepartures.departureDate(dep, now: now, calendar: calendar)
        #expect(date.map { Int($0.timeIntervalSince(now) / 60) } == 10)
        dep.departureTime = "19:00:00"
        #expect(TransitDepartures.departureDate(dep, now: now, calendar: calendar).map { $0 > now } == true)
    }

    @Test func delayPhraseAndClosedForToday() {
        #expect(TransitDepartures.delayPhrase(240) == "4 min late")
        #expect(TransitDepartures.delayPhrase(-120) == "2 min early")
        #expect(TransitDepartures.delayPhrase(45) == nil)
        #expect(TransitDepartures.delayPhrase(nil) == nil)
        let night = group([run(at: utc("2026-08-14T10:00:00Z"), serviceDate: "2026-08-14")], labels: true)
        #expect(TransitDepartures.isClosedForToday(night))
        #expect(!TransitDepartures.isClosedForToday(group([run(at: minutes(5))], labels: true)))
        #expect(!TransitDepartures.isClosedForToday([]))
    }
}

/// `transit-alerts.test.ts` and `alert-query.ts`.
struct TransitAlertsTests {
    private let now = Date(timeIntervalSince1970: 1_786_665_600)
    private let hour: TimeInterval = 3600

    private func alert(_ id: String = "a", effect: String = "UNKNOWN_EFFECT", severity: String = "UNKNOWN_SEVERITY",
                       periods: [(TimeInterval?, TimeInterval?)] = [], entities: [ServiceAlert.InformedEntity] = [],
                       posted: Date? = nil) -> ServiceAlert {
        ServiceAlert(id: id, effect: effect, severity: severity, header: id, postedAt: posted.map(iso),
                     activePeriods: periods.map { .init(start: $0.0.map { iso(now.addingTimeInterval($0)) },
                                                         end: $0.1.map { iso(now.addingTimeInterval($0)) }) },
                     informedEntities: entities)
    }

    @Test func rankToneAndLabel() {
        #expect(TransitAlerts.rank(alert(severity: "SEVERE")) > TransitAlerts.rank(alert(severity: "WARNING")))
        #expect(TransitAlerts.rank(alert(effect: "DETOUR")) == 2)
        #expect(TransitAlerts.tone(alert(effect: "NO_SERVICE")) == .severe)
        #expect(TransitAlerts.tone(alert(effect: "MODIFIED_SERVICE")) == .info)
        #expect(TransitAlerts.effectKey(alert(effect: "DETOUR")) == "DETOUR")
        #expect(TransitAlerts.effectKey(alert(severity: "SEVERE")) == "SEVERE")
        #expect(TransitAlerts.effectKey(alert()) == nil)
        #expect(TransitAlerts.label(alert(effect: "DETOUR")) == "Detour")
        #expect(TransitAlerts.label(alert()) == "Service alert")
    }

    @Test func startEndAndWorst() {
        let spread = alert(periods: [(hour, 2 * hour), (-3 * hour, -2 * hour)])
        #expect(TransitAlerts.start(spread) == ISODate.parse(iso(now.addingTimeInterval(-3 * hour))))
        #expect(TransitAlerts.end(spread) == ISODate.parse(iso(now.addingTimeInterval(2 * hour))))
        #expect(TransitAlerts.start(alert()) == nil)
        #expect(TransitAlerts.worst([alert("x", effect: "DETOUR"), alert("y", effect: "NO_SERVICE")])?.id == "y")
        #expect(TransitAlerts.worst([]) == nil)
    }

    @Test func inEffectPeriodByPeriod() {
        let open = alert(periods: [(-hour, hour)])
        #expect(TransitAlerts.isInEffect(open, now: now) && !TransitAlerts.isUpcoming(open, now: now))
        let overnight = alert(periods: [(-48 * hour, -44 * hour), (4 * hour, 8 * hour)])
        #expect(!TransitAlerts.isInEffect(overnight, now: now))
        #expect(TransitAlerts.isUpcoming(overnight, now: now))
        #expect(TransitAlerts.nextStart(overnight, now: now) == ISODate.parse(iso(now.addingTimeInterval(4 * hour))))
        #expect(TransitAlerts.isInEffect(alert(), now: now))
        let done = alert(periods: [(-4 * hour, -hour)])
        #expect(!TransitAlerts.isInEffect(done, now: now) && !TransitAlerts.isUpcoming(done, now: now))
    }

    @Test func relevance() {
        let live = alert("live", effect: "MODIFIED_SERVICE")
        let worseLater = alert("later", effect: "NO_SERVICE", periods: [(2 * hour, 3 * hour)])
        let severe = alert("severe", effect: "NO_SERVICE")
        let soon = alert("soon", periods: [(hour, 2 * hour)])
        #expect(TransitAlerts.sortedByRelevance([worseLater, live], now: now).map(\.id) == ["live", "later"])
        #expect(TransitAlerts.sortedByRelevance([live, severe], now: now).map(\.id) == ["severe", "live"])
        #expect(TransitAlerts.sortedByRelevance([worseLater, soon], now: now).map(\.id) == ["soon", "later"])
    }

    @Test func alertsForOneThing() {
        let onLine = alert("line", entities: [.init(routeId: "A")])
        let atStop = alert("stop", entities: [.init(routeId: "A", stopId: "s1")])
        let onRun = alert("run", entities: [.init(tripId: "t1")])
        let everywhere = alert("agency", entities: [.init()])
        let all = [onLine, atStop, onRun, everywhere]
        #expect(TransitAlerts.alerts(all, routeId: "A").map(\.id) == ["line", "stop", "agency"])
        #expect(TransitAlerts.alerts(all, routeId: "B").map(\.id) == ["agency"])
        #expect(TransitAlerts.alerts(all, routeId: "A", stopId: "s2").map(\.id) == ["line", "agency"])
        #expect(TransitAlerts.alerts(all, tripId: "t1").map(\.id) == ["run", "agency"])
    }

    @Test func queryKeyIsOrderIndependent() {
        let a = AlertQuery(feedId: "f", routeIds: ["2", "1"], stopIds: ["s"], includeUpcoming: true)
        let b = AlertQuery(feedId: "f", routeIds: ["1", "2"], stopIds: ["s"], includeUpcoming: true)
        #expect(a.key == b.key)
        #expect(a.key == "f|1,2|s||u")
        #expect(AlertQuery(feedId: "f").isEmpty)
    }

    @Test func whenAndTiming() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        let us = Locale(identifier: "en_US")
        #expect(TransitAlerts.when(alert(periods: [(-hour, 30.0 * 60)]), now: now, calendar: calendar, locale: us)?.hasPrefix("Until ") == true)
        #expect(TransitAlerts.when(alert(periods: [(-hour, 3 * hour)]), now: now, calendar: calendar, locale: us) == nil)
        #expect(TransitAlerts.when(alert(periods: [(30 * hour, 31 * hour)]), now: now, calendar: calendar, locale: us) == "Tomorrow")
        #expect(TransitAlerts.when(alert(periods: [(3 * 24 * hour, Optional<TimeInterval>.none)]), now: now, calendar: calendar, locale: us) == "Mon")
        #expect(TransitAlerts.timing(alert(posted: now), now: now)?.hasPrefix("Posted ") == true)
        #expect(TransitAlerts.timing(alert(periods: [(hour, nil)]), now: now)?.hasPrefix("Starts ") == true)
        #expect(TransitAlerts.timing(alert(periods: [(-hour, nil)]), now: now)?.hasPrefix("In effect since ") == true)
        #expect(TransitAlerts.timing(alert(), now: now) == nil)
    }
}

/// `alert-service-overrides.test.ts`.
struct AlertServiceOverridesTests {
    private let now = Date()
    private let hour: TimeInterval = 3600

    private var parade: ServiceAlert {
        ServiceAlert(id: "parade", effect: "DETOUR",
                     activePeriods: [.init(start: iso(now.addingTimeInterval(-hour)), end: iso(now.addingTimeInterval(hour)))],
                     informedEntities: ["2", "3", "4"].map { .init(routeId: $0, stopId: "238") })
    }

    private func dep(_ route: String, _ offset: TimeInterval?) -> TransitDeparture {
        TransitDeparture(route: .init(id: route), departureAt: offset.map { iso(now.addingTimeInterval($0)) })
    }

    @Test func dropsRunsInsideTheWindowOnly() {
        let out = TransitAlerts.withoutSkipped([dep("2", 300), dep("4", 2 * hour)], alerts: [parade], stopIds: ["238"])
        #expect(out.map(\.route.id) == ["4"])
    }

    @Test func leavesOtherRoutesStopsAndUntimedRuns() {
        #expect(TransitAlerts.withoutSkipped([dep("5", 300)], alerts: [parade], stopIds: ["238"]).count == 1)
        #expect(TransitAlerts.withoutSkipped([dep("2", 0)], alerts: [parade], stopIds: ["999"]).count == 1)
        #expect(TransitAlerts.withoutSkipped([dep("3", 0)], alerts: [parade], stopIds: ["238N", "238"]).isEmpty)
        #expect(TransitAlerts.withoutSkipped([dep("2", nil)], alerts: [parade], stopIds: ["238"]).count == 1)
    }

    @Test func stopSkipsAcrossRoutes() {
        let extra = ServiceAlert(id: "x", effect: "NO_SERVICE", informedEntities: [.init(routeId: "5", stopId: "239"), .init(routeId: "6")])
        let added = ServiceAlert(id: "y", effect: "ADDITIONAL_SERVICE", informedEntities: [.init(routeId: "7", stopId: "238")])
        let skips = TransitAlerts.stopSkips([parade, extra, added])
        #expect(skips["238"] == ["2", "3", "4"])
        #expect(skips["239"] == ["5"])
    }
}

/// `station-lines.ts`.
struct StationLinesTests {
    private func route(_ id: String, _ via: TransitStopInfo.StationRoute.Via?, distance: Double? = nil, color: String? = nil) -> TransitStopInfo.StationRoute {
        .init(id: id, shortName: id, color: color, via: via, distanceM: distance)
    }

    @Test func ownLinesInBulletOrderDimmedWhenNotRunning() {
        let lines = StationLines.own([route("2", .station, color: "D82233"), route("A", nil, color: "0062CF"), route("G", .transfer)],
                                     running: ["A"])
        #expect(lines.map(\.route.id) == ["A", "2"])
        #expect(lines.map(\.inService) == [true, false])
        #expect(StationLines.own([route("2", .station)], running: []).allSatisfy { $0.inService })
    }

    @Test func transfersThenNearbyByDistance() {
        let lines = StationLines.transfers([route("M60", .nearby, distance: 120), route("Z", .transfer), route("J", .transfer),
                                            route("B15", .nearby, distance: 40), route("1", .station)])
        #expect(lines.map(\.id) == ["J", "Z", "B15", "M60"])
    }

    @Test func servedLessAlertSkips() {
        let skip = ServiceAlert(id: "s", effect: "NO_SERVICE", informedEntities: [.init(routeId: "2", stopId: "p")])
        let runs = [TransitDeparture(route: .init(id: "2")), TransitDeparture(route: .init(id: "3"))]
        #expect(StationLines.served(runs, alerts: [skip], stopIds: ["s", "p"]) == ["3"])
    }
}

/// `transit-alerts.store.test.ts`.
struct TransitAlertsStoreTests {
    private actor Counter {
        var calls: [AlertQuery] = []
        func record(_ query: AlertQuery) { calls.append(query) }
    }

    @Test func asksNothingWithoutIdsAndCachesAnswers() async {
        let counter = Counter()
        let store = TransitAlertsStore(fetcher: { query in
            await counter.record(query)
            return [ServiceAlert(id: "a")]
        })
        #expect(await store.alerts(AlertQuery(feedId: "f")).isEmpty)
        let query = AlertQuery(feedId: "f", routeIds: ["1"])
        #expect(await store.alerts(query).map(\.id) == ["a"])
        #expect(await store.alerts(query).map(\.id) == ["a"])
        #expect(await counter.calls.count == 1)
    }

    @Test func sharesOneRequestAndCachesFailureAsNone() async {
        let counter = Counter()
        let store = TransitAlertsStore(fetcher: { query in
            await counter.record(query)
            try await Task.sleep(for: .milliseconds(50))
            throw ApiError.emptyResponse
        })
        let query = AlertQuery(feedId: "f", stopIds: ["s"])
        async let first = store.alerts(query)
        async let second = store.alerts(query)
        let (a, b) = await (first, second)
        #expect(a.isEmpty && b.isEmpty)
        #expect(await store.alerts(query).isEmpty)
        #expect(await counter.calls.count == 1)
    }

    @Test func expiresAfterAMinute() async {
        let counter = Counter()
        var clock = Date()
        let store = TransitAlertsStore(fetcher: { query in
            await counter.record(query)
            return []
        }, now: { clock })
        let query = AlertQuery(feedId: "f", tripIds: ["t"])
        _ = await store.alerts(query)
        clock = clock.addingTimeInterval(61)
        _ = await store.alerts(query)
        #expect(await counter.calls.count == 2)
    }
}

/// The board as the card and tab build it.
struct StopBoardTests {
    @Test func alertQueryNamesTheStopItsParentAndEveryRoute() {
        var info = TransitStopInfo(stopId: "s", feedId: "f",
                                   departures: [TransitDeparture(route: .init(id: "2")), TransitDeparture(route: .init(id: "3")),
                                                TransitDeparture(route: .init(id: "2"))])
        info.parentStation = "p"
        #expect(StopBoard.alertQuery(info) == AlertQuery(feedId: "f", routeIds: ["2", "3"], stopIds: ["s", "p"], includeUpcoming: true))
        #expect(StopBoard.alertQuery(TransitStopInfo(stopId: "s")) == nil)
    }

    @Test func decodesTheWidgetLeniently() throws {
        let json = #"{"stopId":"886","feedId":"place_TRANCT","code":"45058","hasMore":true,"departures":[{"route":{"id":"501","shortName":"501"},"departureAt":"2026-12-07T06:22:00Z","realTime":true,"delay":120},{"broken":true}],"routes":[{"id":"501","via":"station"},{"id":"9","via":"elsewhere"}],"transferStations":[]}"#
        let info = try JSONDecoder().decode(TransitStopInfo.self, from: Data(json.utf8))
        #expect(info.departures.count == 1)
        #expect(info.departures[0].delay == 120)
        #expect(info.hasMore)
        #expect(info.routes.map(\.id) == ["501"])
    }
}
