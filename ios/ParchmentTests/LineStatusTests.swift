import Foundation
@testable import ParchmentKit
import Testing

struct LineStatusTests {
    private let now = Date(timeIntervalSince1970: 1_796_860_800 + 8 * 3600)
    private let blue = WatchedLine(feedId: "lynx", routeId: "501", name: "Blue Line", bullet: LineBullet(label: "Blue", color: "0072CE"))
    private let gold = WatchedLine(feedId: "lynx", routeId: "510", name: "", bullet: LineBullet(label: "Gold", color: "D4A017"))

    private func alert(_ id: String, route: String, effect: String = "SIGNIFICANT_DELAYS", severity: String = "UNKNOWN_SEVERITY",
                       feed: String? = "lynx", startsIn: Double? = nil) -> ServiceAlert {
        var alert = ServiceAlert(id: id, effect: effect, severity: severity, header: "Header \(id)",
                                 activePeriods: startsIn.map { [.init(start: ISODate.format(now.addingTimeInterval($0)))] } ?? [],
                                 informedEntities: [.init(routeId: route)])
        alert.feedId = feed
        return alert
    }

    @Test func silentWithNoAlertsOrOnlyNoticesAndUpcomingOnes() {
        #expect(LineStatus.problems([blue, gold], alerts: [], now: now).isEmpty)
        #expect(LineStatus.problems([blue], alerts: [alert("a", route: "501", effect: "ADDITIONAL_SERVICE"),
                                                     alert("b", route: "501", startsIn: 3600)], now: now).isEmpty)
    }

    @Test func speaksUpForTheLinesRiddenWorstFirst() {
        let problems = LineStatus.problems([blue, gold], alerts: [alert("a", route: "501"), alert("b", route: "510", effect: "NO_SERVICE", severity: "SEVERE"),
                                                                  alert("c", route: "999")], now: now)
        #expect(problems.map(\.line.routeId) == ["510", "501"])
        #expect(problems[0].severe)
        #expect(problems[1].header == "Header a")
    }

    @Test func anotherFeedsAlertOnTheSameRouteIdDoesNotCount() {
        #expect(LineStatus.problems([blue], alerts: [alert("a", route: "501", feed: "cats")], now: now).isEmpty)
    }

    @Test func linesAtStopsComeOnceEachNamedByLongNameElseBullet() {
        let route = TransitDeparture.Route(id: "501", shortName: "Blue", longName: "Blue Line", color: "0072CE")
        let board = NearbyBoard(stop: .init(feedId: "lynx", name: "7th St", lat: 35.2, lng: -80.8),
                                departures: [TransitDeparture(route: route), TransitDeparture(route: route),
                                             TransitDeparture(route: .init(id: "510", shortName: "Gold"))])
        let lines = LineStatus.watched([board]) { route, _ in LineBullet(label: route.shortName ?? "") }
        #expect(lines.map(\.name).sorted() == ["Blue Line", "Gold"])
        #expect(LineStatus.queries(lines) == [AlertQuery(feedId: "lynx", routeIds: lines.map(\.routeId))])
    }

    @Test func watchesLinesRiddenLatelyBesideTheSavedOnes() {
        let six = WatchedLine(feedId: "nyct", routeId: "6", name: "", bullet: LineBullet(label: "6", color: "00933C"))
        let lines = LineStatus.watched([blue, gold], ridden: [six, blue])
        #expect(lines.count == 3)
        #expect(Set(lines.map(\.routeId)) == ["501", "510", "6"])
        #expect(lines.first { $0.routeId == "6" }?.name == "6")
    }
}
