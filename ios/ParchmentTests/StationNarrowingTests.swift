@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's `station-symbols.test.ts` for narrowing and board service, `drawn-routes.test.ts`, and the route band of
/// `layer-slots.test.ts`.
struct StationNarrowingTests {
    private typealias S = StationSymbols

    /// Four stops up one avenue, about 1.1 km apart.
    private let stops = [40.75, 40.76, 40.77, 40.78].map { Coordinates(lat: $0, lng: -73.99) }
    private let rows = { (name: String) in name.split(separator: " ").count }

    private func station(_ name: String, _ at: Coordinates, _ routes: String, _ extra: S.Props = [:]) -> (Coordinates, S.Props) {
        let colors = routes.split(separator: ",").map { _ in "2850AD" }.joined(separator: ",")
        let p: S.Props = ["ftype": "station", "name": name, "routes": routes, "labels": routes, "route_colors": colors, "gtfs_ids": "f-x-nyc:\(name)"]
        return (at, p.merging(extra) { $1 })
    }

    private func marker(_ at: Coordinates, _ routes: String) -> (Coordinates, S.Props) {
        (at, ["ftype": "marker", "routes": routes, "route_colors": "FCCC0A,FF6319", "dots": "FCCC0A@2", "nmarkers": 1])
    }

    private func cat(_ at: Coordinates, _ route: String) -> (Coordinates, S.Props) {
        (at, ["ftype": "cat", "label": route, "route": route])
    }

    private var symbols: [(Coordinates, S.Props)] {
        [station("A1", stops[0], "A,C"), station("A2", stops[1], "A"), station("Q1", stops[3], "Q"), marker(stops[0], "A,C"),
         cat(Coordinates(lat: 40.755, lng: -73.99), "A")]
    }

    private func shown(_ view: S.View) -> [S.Props] { S.shown(symbols, view: view, rows: rows) { $0 }.map(\.1) }
    private func names(_ shown: [S.Props]) -> [String?] { shown.map { ($0["name"] ?? $0["label"]) as? String } }

    @Test func matchesAPlatformToEntranceOffsetButNotTheNextStation() {
        #expect(S.nearAnyStop(Coordinates(lat: 40.7505, lng: -73.9905), stops))
        #expect(!S.nearAnyStop(Coordinates(lat: 40.755, lng: -73.99), stops))
    }

    @Test func narrowsToTheIsolatedLineAndRedrawsItsMarkersInItsColour() {
        let isolated = shown(S.View(isolatedRoute: "A"))
        #expect(names(isolated) == ["A1", "A2", nil, "A"])
        #expect(isolated[2]["icon"] as? String == "dots-FCCC0A@0")
    }

    @Test func narrowsFurtherToTheRunningPathOnceItsKnown() {
        #expect(names(shown(S.View(isolatedRoute: "A", isolatedStops: [stops[1]]))) == ["A2"])
    }

    @Test func keepsATripsLegStopsOnTheLineItRidesAndABulletBetweenThem() {
        let legs = [S.TripLeg(routes: ["A"], stops: Array(stops[0..<3])), S.TripLeg(routes: ["Q", "f3:2"], stops: [stops[3]])]
        #expect(S.tripLeg(at: stops[1], station("S", stops[1], "C,A").1, legs: legs) == "A")
        #expect(S.tripLeg(at: stops[3], station("S", stops[3], "f3:2").1, legs: legs) == "f3:2")
        #expect(S.tripLeg(at: stops[3], station("Beyond", stops[3], "A").1, legs: legs) == nil)
        #expect(S.tripLeg(at: stops[1], station("Other", stops[1], "C").1, legs: legs) == nil)
        #expect(S.tripLeg(at: Coordinates(lat: 40.755, lng: -73.99), cat(stops[0], "A").1, legs: legs) == "A")
        #expect(S.tripLeg(at: stops[3], cat(stops[3], "Q").1, legs: legs) == nil)
        #expect(names(shown(S.View(tripLegs: [S.TripLeg(routes: ["Q"], stops: [stops[3]])]))) == ["Q1"])
    }

    @Test func takesTheTilesStationsOffWhileADrawnRouteIsOn() {
        #expect(shown(S.View(drawn: true)).isEmpty)
        #expect(shown(S.View()).count == 5)
    }

    @Test func mergesEveryBoardsRoutesAndLooksThemUpByTheFeedsOwnStopId() {
        #expect(S.merge([["250": ["2", "3"]], ["250": ["3"], "251": ["4"]]]) == ["250": ["2", "3"], "251": ["4"]])
        #expect(S.merge([]) == nil)
        let service: S.StopService = ["250N": ["3"]]
        #expect(S.service(service, ["gtfs_ids": "f-dr5r-nyctsubway:250;f-dr5r-nyctsubway:250N"]) == ["3"])
        #expect(S.service(service, ["gtfs_ids": "f-dr5r-nyctsubway:999"]) == nil)
        #expect(S.service(nil, ["gtfs_ids": "f-dr5r-nyctsubway:250N"]) == nil)
    }

    @Test func fadesTheBulletsABoardSaysArentRunningByBareRouteIdOverTheTimetable() {
        let hub = station("Hub", stops[0], "A,f3:C,E").1
        #expect(S.prepare(hub, at: nil, classesOff: [], rows: rows, running: ["A", "C"])["brow"] as? String
            == "row-blt-2850AD--A|blt-2850AD--f3:C|blt-2850AD--E~")
        let timed = station("Timed", stops[0], "A,C", ["acts": String(repeating: "0", count: 42) + ";" + String(repeating: "0", count: 42)]).1
        #expect(S.prepare(timed, at: ServiceHour(day: 0, hour: 15), classesOff: [], rows: rows, running: ["A", "C"])["brow"] as? String
            == "row-blt-2850AD--A|blt-2850AD--C")
        #expect(shown(S.View(stopService: ["A1": ["A"]]))[0]["brow"] as? String == "row-blt-2850AD--A|blt-2850AD--C~")
    }

    // MARK: Drawn routes

    private func route(_ stops: [DrawnRoute.Stop]? = nil, coordinates: [[Double]]? = [[-74, 40.7], [-73.9, 40.7]]) -> DrawnRoute {
        DrawnRoute(color: "#ff6600", coordinates: coordinates, stops: stops ?? ["First", "Middle", "Last"].enumerated().map {
            DrawnRoute.Stop(name: $1, point: Coordinates(lat: 40.7, lng: -74 + Double($0) * 0.05), bullets: [])
        })
    }

    @Test func normalisesALineColourOrFallsBackToTheDefault() {
        #expect(DrawnRoutes.hex("#ff6600") == "FF6600")
        #expect(DrawnRoutes.hex("ab12cd") == "AB12CD")
        #expect(DrawnRoutes.hex(nil) == "007CBF")
        #expect(DrawnRoutes.hex("red") == "007CBF")
    }

    @Test func drawsOnlyRoutesWithStopsOrALineAndOnlyTheirOwnLines() {
        let empty = route([], coordinates: [[-74, 40.7]])
        let stopsOnly = route(coordinates: nil)
        #expect(DrawnRoutes.drawable([empty, stopsOnly]) == [stopsOnly])
        #expect(DrawnRoutes.lines([stopsOnly]) == nil)
        #expect(DrawnRoutes.lines([route()])?["features"]?.arrayValue?.first?["properties"]?["color"] == .string("#FF6600"))
    }

    @Test func givesEachStopADotAndALabelledStationRankingTheEnds() {
        let symbols = DrawnRoutes.stationSymbols([route()], rows: { $0.count })
        #expect(symbols[0].1["icon"] as? String == "dots-FF6600@0")
        #expect(symbols[1].1["name"] as? String == "First")
        #expect(symbols[1].1["nrows"] as? Int == 5)
        #expect(symbols.filter { $0.1["ftype"] as? String == "station" }.map { $0.1["imp"] as? Int } == [1, 0, 1])
    }

    @Test func buildsABulletStripFromDistinctShortLabels() {
        let bullets = [DrawnRoute.Bullet(label: "X", color: "#123456"), DrawnRoute.Bullet(label: "X", color: "#123456"),
                       DrawnRoute.Bullet(label: "Y", shape: "diamond"), DrawnRoute.Bullet(label: "Orange Line"), DrawnRoute.Bullet(label: "")]
        let hub = DrawnRoute.Stop(name: "Hub", point: Coordinates(lat: 40.7, lng: -74), bullets: bullets)
        #expect(DrawnRoutes.stationSymbols([route([hub])], rows: rows)[1].1["brow"] as? String == "row-blt-123456--X|blt-007CBF-diamond-Y")
    }

    // MARK: Route band

    private let style: [RouteBand.Layer] = [
        .init(id: "Minor road", symbol: false), .init(id: "portolan-ribbon-mta-steady", symbol: false),
        .init(id: "Building 3D", symbol: false), .init(id: "portolan-ribbon-mta-steady-ghost", symbol: false),
        .init(id: "portolan-station-markers", symbol: true), .init(id: "Road labels", symbol: true),
    ]

    @Test func putsATripLineAboveEveryRibbonGhostsIncludedAndUnderTheStations() {
        #expect(RouteBand.aboveTransit(style, band: []) == RouteBand.Before(id: "portolan-station-markers"))
        #expect(RouteBand.aboveTransit(style.filter { !$0.id.hasPrefix("portolan-") }, band: []) == nil)
    }

    @Test func liftsATripLineBackOverARibbonMountedAboveIt() {
        let trip: [RouteBand.Layer] = [.init(id: "trip-a-case", symbol: false), .init(id: "trip-a", symbol: false)]
        let band: Set<String> = ["trip-a-case", "trip-a"]
        let lift = RouteBand.lift([style[0]] + trip + Array(style.dropFirst()), band: band)
        #expect(lift?.ids == ["trip-a-case", "trip-a"])
        #expect(lift?.before == RouteBand.Before(id: "portolan-station-markers"))
        #expect(RouteBand.lift(Array(style.prefix(4)) + trip + Array(style.dropFirst(4)), band: band) == nil)
        #expect(RouteBand.lift(style, band: band) == nil)
    }
}
