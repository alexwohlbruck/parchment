import Foundation
@testable import ParchmentKit
import Testing

struct NearbyDeparturesTests {
    private let now = Date(timeIntervalSince1970: 1_796_860_800 + 18 * 3600)
    private let here = Coordinates(lat: 40.7527, lng: -73.9772)

    private func run(_ route: String, _ headsign: String, in minutes: Double, live: Bool = false, cancelled: Bool = false) -> TransitDeparture {
        var dep = TransitDeparture(route: .init(id: route, shortName: route), departureAt: ISODate.format(now.addingTimeInterval(minutes * 60)),
                                   realTime: live, headsign: headsign)
        dep.cancelled = cancelled
        return dep
    }

    private func board(_ name: String, distance: Double, _ departures: [TransitDeparture]) -> NearbyBoard {
        NearbyBoard(stop: .init(feedId: "nyct", name: name, lat: 40.752, lng: -73.977, distance: distance), departures: departures)
    }

    private func stations(_ boards: [NearbyBoard], max: Int = 2) -> [NearbyStation] {
        NearbyDepartures.stations(boards, here: here, now: now, unknownDirection: "", maxStations: max) { route, _ in
            LineBullet(label: route.shortName ?? "")
        }
    }

    @Test func platformsOfOneStationMergeAndTheNearestComesFirst() {
        let result = stations([
            board("Times Sq", distance: 900, [run("1", "Uptown", in: 2)]),
            board("Grand Central – 42 St", distance: 120, [run("7", "Flushing", in: 4)]),
            board("Grand Central - 42 st", distance: 80, [run("4", "Woodlawn", in: 6)]),
        ])
        #expect(result.map(\.name) == ["Grand Central – 42 St", "Times Sq"])
        #expect(result[0].distance == 80)
        #expect(result[0].lines.map(\.bullet.label) == ["7", "4"])
    }

    @Test func oneRowPerLineAndDirectionWithItsNextThreeRuns() {
        let result = stations([board("Grand Central", distance: 50, [
            run("7", "Flushing", in: 10), run("7", "Flushing", in: 4, live: true), run("7", "Flushing", in: 17), run("7", "Flushing", in: 25),
            run("7", "Hudson Yards", in: 2), run("7", "Flushing", in: 1, cancelled: true),
        ])])
        let lines = result[0].lines
        #expect(lines.map(\.headsign) == ["Hudson Yards", "Flushing"])
        #expect(lines[1].departures == [4, 10, 17].map { now.addingTimeInterval($0 * 60) })
        #expect(lines[1].realtime)
    }

    @Test func alertsInEffectMarkTheirLinesOnly() {
        let marked = NearbyDepartures.marking(stations([board("Grand Central", distance: 50, [run("7", "Flushing", in: 3), run("4", "Woodlawn", in: 5)])]),
                                              alerts: [ServiceAlert(id: "a", effect: "SIGNIFICANT_DELAYS", informedEntities: [.init(routeId: "7")]),
                                                       ServiceAlert(id: "b", activePeriods: [.init(start: ISODate.format(now.addingTimeInterval(3600)))],
                                                                    informedEntities: [.init(routeId: "4")])],
                                              now: now)
        #expect(marked[0].lines.map(\.alert) == [true, false])
    }

    @Test func laterMomentsDropRunsGoneByAndReorder() {
        let result = stations([board("Grand Central", distance: 50, [run("7", "Flushing", in: 2), run("7", "Flushing", in: 9), run("4", "Woodlawn", in: 5)])])
        let later = NearbyDepartures.at(now.addingTimeInterval(3 * 60), result)
        #expect(later[0].lines.map(\.headsign) == ["Woodlawn", "Flushing"])
        #expect(NearbyDepartures.times(later[0].lines[1].departures, now: now.addingTimeInterval(3 * 60)).next == t("directions.departure.minutes", ["n": 6]))
    }

    @Test func laterRunsSayTheUnitOnce() {
        let runs = [2.0, 9, 15].map { now.addingTimeInterval($0 * 60) }
        let times = NearbyDepartures.times(runs, now: now)
        #expect(times.next == t("directions.departure.minutes", ["n": 2]))
        #expect(times.later == "9, " + t("directions.departure.minutes", ["n": 15]))
        #expect(NearbyDepartures.times([runs[0]], now: now).later == nil)
    }
}
