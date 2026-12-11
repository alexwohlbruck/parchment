import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private typealias Stop = TransitRouteDetail.Stop

private func stop(_ id: String, _ lng: Double, lat: Double = 0, parent: String? = nil) -> Stop {
    Stop(stopId: id, stopName: id, parentStation: parent, lat: lat, lng: lng, distanceAlongRoute: lng * 100_000)
}

private let line = [stop("a", 0), stop("b", 0.01), stop("c", 0.02), stop("d", 0.03)]
private let shape: [[Double]] = [[0, 0], [0.03, 0]]

private func served(_ stops: [Stop] = line, overrides: ServedStops.Overrides = .init(), read: Set<String> = [],
                    running: [String: Set<String>] = [:]) -> [String] {
    ServedStops.served(stops, routeId: "R", overrides: overrides, boardsRead: read, runningAt: running,
                       shapeDistance: ServedStops.shapeDistances(stops, coordinates: shape)).map(\.stopId)
}

/// `served-stops.test.ts`.
struct ServedStopsTests {
    @Test func measuresEachStopToTheShape() {
        let d = ServedStops.shapeDistances([stop("on", 0.01), stop("off", 0.01, lat: 0.01)], coordinates: shape)
        #expect(abs(d["on"]!) < 1e-6)
        #expect(abs(d["off"]! - 1105.4) < 0.1)
        #expect(ServedStops.shapeDistances(line, coordinates: nil).isEmpty)
        #expect(ServedStops.shapeDistances(line, coordinates: [[0, 0]]).isEmpty)
    }

    @Test func wholeLineWithoutBoardsOrAlerts() {
        #expect(served() == ["a", "b", "c", "d"])
    }

    @Test func dropsAStopWhoseBoardOmitsTheLineAndKeepsUnreadOnes() {
        #expect(served(read: ["a", "b"], running: ["a": ["R"], "b": ["Q"]]) == ["a", "c", "d"])
    }

    @Test func alertsSkipByParentAndAddOnlyBetweenConfirmedStops() {
        let read: Set<String> = ["a", "b", "c", "d"]
        let running: [String: Set<String>] = ["a": ["R"], "b": [], "c": ["R"], "d": []]
        let stops = [line[0], stop("b", 0.01, parent: "B"), line[2], line[3]]
        #expect(served(stops, overrides: .init(serves: ["B", "d"]), read: read, running: running) == ["a", "b", "c"])
        #expect(served(stops, overrides: .init(skips: ["c"]), read: read, running: running) == ["a"])
    }

    @Test func aStopOffTheTrackIsNeverAdded() {
        let stops = [line[0], stop("b", 0.01, lat: 0.01), line[2], line[3]]
        let running: [String: Set<String>] = ["a": ["R"], "b": [], "c": ["R"], "d": ["R"]]
        #expect(served(stops, overrides: .init(serves: ["b"]), read: ["a", "b", "c", "d"], running: running) == ["a", "c", "d"])
    }

    @Test func aPathOfNothingIsTheWholeLine() {
        #expect(served(read: ["a", "b", "c", "d"], running: ["a": [], "b": [], "c": [], "d": []]) == ["a", "b", "c", "d"])
    }

    @Test func skipAlertsEmptyABoardByStopOrParent() {
        let stops = [line[0], stop("b", 0.01, parent: "B")]
        let running = ServedStops.runningAt(["a": ["R", "Q"], "b": ["R"]], stops: stops, skips: ["a": ["Q"], "B": ["R"]])
        #expect(running == ["a": ["R"], "b": []])
    }

    @Test func trimsTheShapeToTheServedSpan() throws {
        let slice = try #require(ServedStops.runningSlice(shape, served: [line[1], line[2]]))
        #expect(abs(slice.first![0] - 0.01) < 1e-6)
        #expect(abs(slice.last![0] - 0.02) < 1e-6)
        #expect(ServedStops.runningSlice(shape, served: [line[1]]) == nil)
        #expect(ServedStops.runningSlice(nil, served: line) == nil)
    }
}

/// `alert-service-overrides.test.ts`, the serve and skip pairs.
struct LineServiceOverridesTests {
    private func alert(_ effect: String, _ entities: [(String?, String?)]) -> ServiceAlert {
        ServiceAlert(id: effect, effect: effect, informedEntities: entities.map { .init(routeId: $0.0, stopId: $0.1) })
    }

    @Test func readsServesAndSkipsForTheLineOnly() {
        let overrides = TransitAlerts.serviceOverrides([
            alert("MODIFIED_SERVICE", [("4", "236"), ("4", "237"), ("2", "235")]),
            alert("DETOUR", [("4", "238")]),
            alert("NO_SERVICE", [("4", "640")]),
            alert("SIGNIFICANT_DELAYS", [("4", "100")]),
            alert("NO_SERVICE", [("4", nil), (nil, "641")]),
        ], routeId: "4")
        #expect(overrides.serves == ["236", "237"])
        #expect(overrides.skips == ["238", "640"])
    }
}

/// `stop-spine.test.ts`.
struct StopSpineTests {
    private let centers: [Double] = [10, 50, 130]

    @Test func interpolatesBetweenStopsEitherWay() {
        #expect(StopSpine.interpolate(centers: centers, along: [0, 100, 300], distance: 50) == 30)
        #expect(StopSpine.interpolate(centers: centers, along: [0, 100, 300], distance: 200) == 90)
        #expect(StopSpine.interpolate(centers: centers, along: [0, 100, 300], distance: -40) == 10)
        #expect(StopSpine.interpolate(centers: centers, along: [0, 100, 300], distance: 900) == 130)
        #expect(StopSpine.interpolate(centers: centers, along: [300, 100, 0], distance: 200) == 30)
        #expect(StopSpine.interpolate(centers: centers, along: [300, 100, 0], distance: 0) == 130)
        #expect(StopSpine.interpolate(centers: [10, 50], along: [100, 100], distance: 100) == 10)
    }

    @Test func placesARunByItsTimetable() {
        #expect(StopSpine.timetablePosition(centers: centers, times: [0, 100, 300], now: 50) == 30)
        #expect(StopSpine.timetablePosition(centers: centers, times: [0, nil, 300], now: 150) == 70)
        #expect(StopSpine.timetablePosition(centers: centers, times: [nil, 100, 300], now: 20) == 50)
        #expect(StopSpine.timetablePosition(centers: centers, times: [0, 100, 300], now: 300) == nil)
        #expect(StopSpine.timetablePosition(centers: centers, times: [nil, nil, nil], now: 5) == nil)
    }
}

/// `transit-route.store.test.ts`: directions, the followed run's direction and times, and the board's run ids.
struct TransitLineTests {
    private let stops = [stop("101N", 0, parent: "101"), stop("102N", 0.01, parent: "102"), stop("103N", 0.02, parent: "103")]

    @Test func directionsRunToEachEnd() {
        #expect(TransitLine.directions(stops) == ["To 103N", "To 101N"])
        #expect(TransitLine.directions([stops[0]]).isEmpty)
        let directions = TransitLine.directions(stops)
        #expect(TransitLine.activeDirection(nil, directions: directions) == "To 103N")
        #expect(TransitLine.activeDirection("Nowhere", directions: directions) == "To 103N")
        #expect(TransitLine.isReversed("To 101N", directions: directions))
        #expect(!TransitLine.isReversed("To 103N", directions: directions))
    }

    @Test func readsARunsDirectionOffItsCalls() {
        let directions = TransitLine.directions(stops)
        let south = [TripStopTime(stopId: "103S", parentStation: "103"), TripStopTime(stopId: "101S", parentStation: "101")]
        #expect(TransitLine.tripDirection(south, stops: stops, directions: directions) == "To 101N")
        #expect(TransitLine.tripDirection(south.reversed(), stops: stops, directions: directions) == "To 103N")
        #expect(TransitLine.tripDirection([south[0]], stops: stops, directions: directions) == nil)
    }

    @Test func filesEachCallUnderPlatformAndStation() {
        let calls = [TripStopTime(stopId: "102S", parentStation: "102", departureTime: "2026-08-14T12:05:00Z"),
                     TripStopTime(stopId: "103N", arrivalTime: "2026-08-14T12:09:00Z")]
        let times = TransitLine.stopTimes(calls)
        #expect(TransitLine.time(at: stops[1], in: times) == ISODate.parse("2026-08-14T12:05:00Z"))
        #expect(TransitLine.time(at: stops[2], in: times) == ISODate.parse("2026-08-14T12:09:00Z"))
        #expect(TransitLine.time(at: stops[0], in: times) == nil)
        let now = ISODate.parse("2026-08-14T12:07:00Z")!
        #expect(TransitLine.isPassed(0, stops: stops, times: times, now: now))
        #expect(TransitLine.isPassed(1, stops: stops, times: times, now: now))
        #expect(!TransitLine.isPassed(2, stops: stops, times: times, now: now))
        #expect(TransitLine.destination(calls, stops: stops) == "103N")
    }

    @Test func aSelectedVehicleMutesTheStopsBehindIt() {
        let now = ISODate.parse("2026-08-14T12:07:00Z")!
        #expect(TransitLine.isPassed(0, stops: stops, times: [:], now: now, selectedAt: 1.4))
        #expect(TransitLine.isPassed(1, stops: stops, times: [:], now: now, selectedAt: 1.4))
        #expect(!TransitLine.isPassed(2, stops: stops, times: [:], now: now, selectedAt: 1.4))
    }

    @Test func boardRunIdsLoseTheirServiceDayAndFeed() {
        #expect(TransitLine.boardRunTripId("20260814_12:05_cats_LYNX-1234", feedId: "cats") == "LYNX-1234")
        #expect(TransitLine.boardRunTripId("cats_LYNX-1234", feedId: "cats") == "LYNX-1234")
        #expect(TransitLine.boardRunTripId("LYNX-1234", feedId: "cats") == "LYNX-1234")
    }

    @Test func unknownServiceIsRunning() {
        #expect(TransitLine.isRunning("Q", at: stops[0], known: [], runningAt: [:]))
        #expect(!TransitLine.isRunning("Q", at: stops[0], known: ["101N"], runningAt: ["101N": ["R"]]))
    }
}

/// The page model against a stubbed server: load, recents, served stops and following a run.
@MainActor struct TransitRouteModelTests {
    private static let detail = #"""
    {"feedId":"cats","routeId":"501","routeShortName":"BLUE","routeLongName":"LYNX Blue Line","routeColor":"0072BC","routeType":0,
     "agencyName":"CATS","coordinates":[[0,0],[0.03,0]],"relatedRouteIds":[],
     "stops":[{"stopId":"a","stopName":"A","lat":0,"lng":0,"distanceAlongRoute":0},
              {"stopId":"b","stopName":"B","lat":0,"lng":0.01,"distanceAlongRoute":1000},
              {"stopId":"c","stopName":"C","lat":0,"lng":0.02,"distanceAlongRoute":2000}]}
    """#

    private func model(trip: String? = nil, status: Int = 200, recorded: @escaping (TransitRouteDetail) -> Void = { _ in })
        -> (TransitRouteModel, StubServer.Stub) {
        let (api, stub) = StubServer.client { request in
            switch request.url!.path() {
            case "/transit/route-detail": status == 200 ? .init(json: Self.detail) : .init(status: status, json: #"{"message":"nope"}"#)
            case "/transit/service-at-stops": .init(json: #"{"running":{"a":["501"],"b":["502"],"c":["501"]},"feedOnestopId":"f-cats"}"#)
            case "/transit/trip-stops": .init(json: #"{"stops":[{"stopId":"c","departureTime":"2026-08-14T12:00:00Z"},{"stopId":"a","arrivalTime":"2026-08-14T12:10:00Z"}]}"#)
            default: .init(json: #"{"alerts":[]}"#)
            }
        }
        api.baseURL = URL(string: "http://localhost:5000")!
        let alerts = TransitAlertsStore(fetcher: { _ in [] })
        return (TransitRouteModel(feedId: "cats", routeId: "501", query: TransitRouteQuery(trip: trip), alertsStore: alerts, api: api,
                                  recents: recorded), stub)
    }

    @Test func loadsTheLineRecordsItAndDropsStopsItIsNotCallingAt() async {
        var recorded: [String] = []
        let (model, stub) = model { recorded.append($0.routeId) }
        await model.load()
        #expect(model.phase == .loaded)
        #expect(recorded == ["501"])
        #expect(model.feedOnestopId == "f-cats")
        #expect(model.displayStops(.now).map(\.stopId) == ["a", "c"])
        #expect(model.overlay(.now)?.stops.map(\.name) == ["A", "C"])
        let detail = stub.requests.first { $0.url!.path() == "/transit/route-detail" }
        #expect(detail?.url?.query()?.contains("feedId=cats") == true)
    }

    @Test func followsARunAndTurnsToFaceIt() async throws {
        let (model, _) = model(trip: "T1")
        await model.load()
        for _ in 0..<50 where model.tripCalls.isEmpty { try await Task.sleep(for: .milliseconds(20)) }
        #expect(model.activeDirection == "To A")
        #expect(model.isReversed)
        #expect(model.followedDestination == "A")
        #expect(model.query.trip == "T1")
        model.follow(nil)
        #expect(model.stopTimes.isEmpty)
        #expect(model.query.trip == nil)
    }

    @Test func aMissingLineIsNotFoundAndAnyOtherFailureCanRetry() async {
        let (missing, _) = model(status: 404)
        await missing.load()
        #expect(missing.phase == .notFound)
        let (broken, _) = model(status: 500)
        await broken.load()
        #expect(broken.phase == .unavailable(offline: false))
    }
}

/// The line page's route and its query.
struct TransitRouteQueryTests {
    @Test func parsesAndWritesDirectionAndRun() {
        let route = RouteParser.route(from: "/transit/route/cats/501?direction=To%20A&trip=T1")
        #expect(route == .transitRoute(feedId: "cats", routeId: "501"))
        #expect(route.transitRouteQuery?.direction == "To A")
        #expect(route.transitRouteQuery?.trip == "T1")
        #expect(RouteParser.path(for: route) == "/transit/route/cats/501?direction=To%20A&trip=T1")
        let vehicle = AppRoute.transitRoute(feedId: "cats", routeId: "501", query: TransitRouteQuery(trip: "T1", vehicle: "V9"))
        #expect(RouteParser.path(for: vehicle) == "/transit/route/cats/501?vehicle=V9")
    }
}

/// A station's children list one row per line.
struct RelatedChildrenTests {
    private func place(_ id: String, _ name: String, preset: String) -> Place {
        var place = Place(id: id)
        place.name = AttributedValue(value: name, sourceId: "osm")
        place.icon = PlaceIcon(category: "commercial_services", icon: "rail-light", iconPack: "maki", presetId: preset)
        return place
    }

    @Test func collapsesTracksOfOneLine() {
        let children = [place("osm/way/1", "LYNX Blue Line", preset: "railway/light_rail"),
                        place("osm/way/2", "LYNX Blue Line", preset: "railway/light_rail"),
                        place("osm/way/3", "LYNX Gold Line", preset: "railway/light_rail"),
                        place("osm/way/4", "East Trade Street", preset: "highway/primary"),
                        place("osm/way/5", "East Trade Street", preset: "highway/primary")]
        #expect(RelatedPlaces.children(children).map(\.id) == ["osm/way/1", "osm/way/3", "osm/way/4", "osm/way/5"])
    }
}
