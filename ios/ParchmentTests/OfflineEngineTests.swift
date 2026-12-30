import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

// Ports of the web's place-index, local-search, coordinate-query, street-router, raptor and offline-trips tests, on
// the fixtures in `web/src/test/fixtures/offline/offline-fixtures.ts`.

private enum Fixture {
    static let both = StreetFlags.foot | StreetFlags.bike
    static let d = 0.001
    static let zone = "America/New_York"

    static func streets(_ nodes: [(Double, Double)], _ edges: [(Int, Int, Int, String?)]) -> StreetsPackage {
        var names: [String] = []
        var encoded: [Int] = []
        var px = 0, py = 0
        for (lng, lat) in nodes {
            let x = Int((lng * 1e6).rounded()), y = Int((lat * 1e6).rounded())
            encoded += [x - px, y - py]
            (px, py) = (x, y)
        }
        let flat = edges.flatMap { from, to, flags, name -> [Int] in
            let a = nodes[from], b = nodes[to]
            let metres = hypot((b.0 - a.0) * 84_000, (b.1 - a.1) * 111_000)
            var index = -1
            if let name { index = names.firstIndex(of: name) ?? { names.append(name); return names.count - 1 }() }
            return [from, to, Int((metres * 10).rounded()), flags, index, 0]
        }
        return StreetsPackage(version: 1, bounds: [-1, -1, 1, 1], nodes: encoded, edges: flat, shapes: [], names: names)
    }

    static let plus = streets([(0, 0), (d, 0), (2 * d, 0), (d, d)], [
        (0, 1, both, "Main St"), (1, 2, both, "Main St"),
        (1, 3, StreetFlags.foot | StreetFlags.bike | StreetFlags.bikeBackwardOnly, "Oak Ave"),
    ])

    static func t(_ h: Int, _ m: Int = 0) -> Int { h * 3600 + m * 60 }
    static func delta(_ times: [Int]) -> [Int] { times.enumerated().map { i, v in i > 0 ? v - times[i - 1] : v } }

    static func timetable(stopLng: (Int) -> Double = { Double($0) * d }) -> TimetablePackage {
        TimetablePackage(
            version: 1, bounds: [-1, -1, 1, 1], startDate: "20261123", days: 2, feeds: [.init(id: "f", timezone: zone)],
            stops: ["West", "Middle", "East"].enumerated().map { i, name in .init(feed: 0, stopId: "s\(i)", name: name, lng: stopLng(i), lat: 0) },
            routes: [.init(feed: 0, routeId: "A", shortName: "A", longName: "", type: 1, color: "0039A6"),
                     .init(feed: 0, routeId: "B", shortName: "B", longName: "", type: 3),
                     .init(feed: 0, routeId: "C", shortName: "C", longName: "", type: 3)],
            patterns: [.init(route: 0, headsign: "Middle", stops: [0, 1]), .init(route: 1, headsign: "East", stops: [1, 2]),
                       .init(route: 2, headsign: "East", stops: [0, 2])],
            trips: [.init(pattern: 0, tripId: "a1", days: 0b11, times: delta([t(9), t(9), t(9, 10), t(9, 10)])),
                    .init(pattern: 1, tripId: "b1", days: 0b11, times: delta([t(9, 5), t(9, 5), t(9, 20), t(9, 20)])),
                    .init(pattern: 1, tripId: "b2", days: 0b11, times: delta([t(9, 15), t(9, 15), t(9, 30), t(9, 30)])),
                    .init(pattern: 2, tripId: "c1", days: 0b10, times: delta([t(9), t(9), t(9, 12), t(9, 12)]))],
            transfers: [])
    }

    static func place(_ id: String, _ name: String, lng: Double = 0, category: String = "amenity/cafe") -> PackagePlace {
        PackagePlace(id: id, name: name, category: category, lng: lng, lat: 0)
    }
}

struct OfflinePlaceIndexTests {
    private let index = PlaceIndex([
        Fixture.place("node/1", "Joe Coffee", lng: 0.05), Fixture.place("node/2", "Joe Coffee"), Fixture.place("node/3", "Coffee Joe"),
        Fixture.place("way/4", "Broadway", category: "highway/primary"), Fixture.place("way/5", "Broadway", lng: 0.001, category: "highway/primary"),
    ])

    @Test func ranksTheExactNameFirstAndTheNearerOfTwo() {
        #expect(index.search("joe coff", near: Coordinates(lat: 0, lng: 0)).map(\.id) == ["node/2", "node/1", "node/3"])
    }

    @Test func keepsOneStretchOfAStreetPerNeighbourhood() {
        #expect(index.search("broadway").map(\.id) == ["way/4"])
    }

    @Test func tokenizesWithoutCaseOrAccents() {
        #expect(Tokenize.words("Café de Flore!") == ["cafe", "de", "flore"])
    }
}

struct OfflinePackagePlaceTests {
    private let stop = PackagePlace(id: "stop/f/s1", name: "7th St", category: "public_transport/station", lng: -80.84, lat: 35.22,
                                    address: .init(housenumber: "1", street: "Main St", city: "Charlotte", state: "NC", postcode: "28202"),
                                    transit: .init(feedId: "f", stopId: "s1", routes: [.init(shortName: "Blue", type: 0), .init(shortName: "Gold", type: 0)]))

    @Test func mapsIdsBothWays() {
        #expect(PackagePlaceMapping.placeId(Fixture.place("way/9", "Park")) == "osm/way/9")
        #expect(PackagePlaceMapping.placeId(stop) == "stop/f/s1")
        #expect(PackagePlaceMapping.rowId(placeId: "osm/node/1") == "node/1")
        #expect(PackagePlaceMapping.rowId(placeId: "stop/f/s1") == "stop/f/s1")
        #expect(PackagePlaceMapping.rowId(placeId: "pelias/abc") == nil)
    }

    @Test func describesStopsByTheirLinesAndOthersByAddress() {
        #expect(PackagePlaceMapping.result(stop).description == "Blue · Gold")
        var park = Fixture.place("way/9", "Park")
        park.address = stop.address
        #expect(PackagePlaceMapping.result(park).description == "1 Main St, Charlotte, NC 28202")
    }

    @Test func givesStopsADeparturesWidget() {
        let place = PackagePlaceMapping.place(stop)
        #expect(place.widgets.first?.widgetType == .transit)
        #expect(place.widgets.first?.params["stopId"] == .string("s1"))
        #expect(PackagePlaceMapping.place(Fixture.place("node/1", "Cafe")).widgets.isEmpty)
    }
}

struct OfflineLocalSearchTests {
    private func saved(_ name: String, _ osm: String, address: String? = nil, lat: Double = 40.7, lng: Double = -74) -> LocalSearch.SavedPlace {
        LocalSearch.SavedPlace(externalIds: ["osm": osm], name: name, address: address, lat: lat, lng: lng)
    }

    @Test func returnsOnlyTheCoordinateWhenTheQueryIsOne() {
        let results = LocalSearch.autocomplete("40.7148341 -73.9915242", saved: [saved("40 Wall St", "node/1")], recents: [])
        #expect(results.map(\.id) == ["coords/40.7148341/-73.9915242"])
        #expect(results.first?.title == "40.7148341, -73.9915242")
    }

    @Test func readsPlusCodesRecoveringShortOnesNearTheCentre() {
        #expect(LocalSearch.autocomplete("87G8P2C7+V2", saved: [], recents: []).first?.id == "coords/40.722188/-73.987437")
        let center = Coordinates(lat: 40.75, lng: -73.98)
        #expect(LocalSearch.autocomplete("P2C7+V2", saved: [], recents: [], center: center).first?.lat == 40.722188)
        #expect(LocalSearch.autocomplete("P2C7+V2 New York", saved: [], recents: [], center: center).isEmpty)
    }

    @Test func readsThreePlainWordsAsWhat3wordsOnlyNearTheMap() {
        #expect(LocalSearch.parseSpacedWhat3words(" Normal  ground FASTER ") == "normal.ground.faster")
        for query in ["normal ground", "normal ground faster deli", "350 5th ave", "filled.count.soap"] {
            #expect(LocalSearch.parseSpacedWhat3words(query) == nil)
        }
        let brooklyn = Coordinates(lat: 40.7, lng: -73.95)
        #expect(LocalSearch.isNearMap(Coordinates(lat: 40.673445, lng: -73.952734), brooklyn))
        #expect(!LocalSearch.isNearMap(Coordinates(lat: 27.633638, lng: 103.297586), brooklyn))
    }

    @Test func matchesWordPrefixesInAnyOrder() {
        for query in ["cafe", "FLORE caf", "de fl"] {
            #expect(LocalSearch.autocomplete(query, saved: [saved("Café de Flore", "node/1")], recents: []).map(\.title) == ["Café de Flore"])
        }
        #expect(LocalSearch.autocomplete("flores", saved: [saved("Café de Flore", "node/1")], recents: []).isEmpty)
    }

    @Test func ranksNameOverAddressAndSavedOverRecent() {
        let recent = RecentPlaceEntry(["id": .string("osm/node/3"), "title": .string("Park Slope Food Coop"), "lat": .number(40.67),
                                       "lng": .number(-73.97), "at": .number(1)])
        let results = LocalSearch.autocomplete("park", saved: [saved("Home", "node/1", address: "12 Park Pl"), saved("Park Slope Library", "node/2")],
                                               recents: [recent])
        #expect(results.map(\.title) == ["Park Slope Library", "Park Slope Food Coop", "Home"])
    }

    @Test func breaksTiesByDistance() {
        let results = LocalSearch.autocomplete("deli", saved: [saved("Deli Far", "node/1", lat: 34.05, lng: -118.24), saved("Deli Near", "node/2", lat: 40.71, lng: -74)],
                                               recents: [], center: Coordinates(lat: 40.71, lng: -74))
        #expect(results.map(\.title) == ["Deli Near", "Deli Far"])
    }

    @Test func readsWhat3wordsAddresses() {
        #expect(LocalSearch.parseWhat3words("///Filled.Count.Soap") == "filled.count.soap")
        #expect(LocalSearch.parseWhat3words("https://w3w.co/filled.count.soap") == "filled.count.soap")
        #expect(LocalSearch.parseWhat3words("coffee") == nil)
    }

    @Test func buildsAPlaceThatStillMatchesItsBookmark() {
        let result = LocalSearch.autocomplete("joe", saved: [saved("Joe’s Pizza", "node/1", address: "7 Carmine St")], recents: [])[0]
        let place = LocalSearch.place(result)
        #expect(place?.externalIds == ["osm": "node/1"])
        #expect(place?.address?.value.formatted == "7 Carmine St")
    }
}

struct OfflineCoordinateQueryTests {
    private let nyc = Coordinates(lat: 40.7148341, lng: -73.9915242)

    @Test func readsADecimalPairHoweverItIsWrapped() {
        for query in ["40.7148341, -73.9915242", "40.7148341 -73.9915242", "(40.7148341, -73.9915242)", "{40.7148341; -73.9915242}",
                      "40.7148341 / -73.9915242", "40.7148341, −73.9915242", "lat: 40.7148341, lng: -73.9915242",
                      "lat=40.7148341&lon=-73.9915242", "geo:40.7148341,-73.9915242;u=35"] {
            #expect(CoordinateQuery.parse(query) == nyc, "\(query)")
        }
    }

    @Test func readsHemispheresAndDegreesMinutesSeconds() {
        for query in ["40.7148341N 73.9915242W", "N40.7148341 W73.9915242", "73.9915242W 40.7148341N"] {
            #expect(CoordinateQuery.parse(query) == nyc, "\(query)")
        }
        #expect(CoordinateQuery.parse(#"40°42'53.4"N 73°59'29.5"W"#) == Coordinates(lat: 40.7148333, lng: -73.9915278))
        #expect(CoordinateQuery.parse("33°52'S 151°12'E") == Coordinates(lat: -33.8666667, lng: 151.2))
    }

    @Test func pullsThePointOutOfMapLinks() {
        #expect(CoordinateQuery.parse("https://www.google.com/maps/@40.7148341,-73.9915242,17z") == nyc)
        #expect(CoordinateQuery.parse("https://www.google.com/maps/search/?api=1&query=40.7148341%2C-73.9915242") == nyc)
        #expect(CoordinateQuery.parse("https://www.openstreetmap.org/#map=17/40.7148341/-73.9915242") == nyc)
    }

    @Test func leavesAddressesAlone() {
        for query in ["123 45", "100 W 42", "40.7N 73.9N", "-40.7S 73.9E", "40.5°30'N 73°W", "coffee", "(coffee)", "91.5, 181.2"] {
            #expect(CoordinateQuery.parse(query) == nil, "\(query)")
        }
        #expect(CoordinateQuery.parse("-122.4194, 37.7749") == Coordinates(lat: 37.7749, lng: -122.4194))
    }
}

struct OfflineStreetRouterTests {
    private let graph = StreetGraph(Fixture.plus)

    @Test func snapsAndWalksTheStreetsBetween() throws {
        let from = try #require(graph.nearestNode(lng: -0.0001, lat: 0, profile: .walking))
        let to = try #require(graph.nearestNode(lng: Fixture.d, lat: Fixture.d + 0.0001, profile: .walking))
        let path = try #require(StreetRouter.shortestPath(graph, from: from, to: to, profile: .walking))
        #expect(path.steps.map(\.edge) == [0, 2])
        #expect(path.distance > 150)
    }

    @Test func takesAOneWayTheWrongWayOnlyWhenNothingElseConnects() {
        #expect(StreetRouter.travelTimes(graph, from: 0, profile: .cycling, maxSeconds: 3600)[3] == nil)
        #expect(StreetRouter.travelTimes(graph, from: 3, profile: .cycling, maxSeconds: 3600)[0] != nil)
        #expect(StreetRouter.shortestPath(graph, from: 0, to: 3, profile: .cycling)?.steps.map(\.edge) == [0, 2])
    }

    @Test func namesATurnWhereTheStreetChanges() throws {
        let path = try #require(StreetRouter.shortestPath(graph, from: 0, to: 3, profile: .walking))
        let steps = StreetRouter.maneuvers(graph, path, profile: .walking)
        #expect(steps.map(\.type) == ["start", "turn", "destination"])
        #expect(steps.map(\.modifier) == [nil, "left", nil])
        #expect(steps.map(\.streetName) == ["Main St", "Oak Ave", nil])
    }
}

struct OfflineTransitTests {
    private let tt = Timetable(Fixture.timetable())
    private var day0: Double { Double(Timetable.localMidnight("20261123", timeZone: Fixture.zone)) }

    @Test func readsLocalMidnightInTheFeedZone() {
        #expect(ISODate.format(Date(timeIntervalSince1970: day0)).hasPrefix("2026-11-23T05:00:00"))
    }

    @Test func changesLinesCatchingTheFirstOnwardRun() throws {
        let journey = try #require(Raptor.plan(tt, .init(access: [(0, 0)], egress: [(2, 0)], departAfter: day0 + Double(Fixture.t(8, 50)))).last)
        let trips = journey.legs.compactMap { leg -> String? in
            if case .ride(_, let run, _, _, _, _) = leg { tt.pkg.trips[run.trip].tripId } else { nil }
        }
        #expect(trips == ["a1", "b2"])
        #expect(journey.arrive == day0 + Double(Fixture.t(9, 30)))
    }

    @Test func runsTripsOnlyOnTheirServiceDays() {
        let monday = Raptor.plan(tt, .init(access: [(0, 0)], egress: [(2, 0)], departAfter: day0 + Double(Fixture.t(8, 50))))
        let tuesday = Raptor.plan(tt, .init(access: [(0, 0)], egress: [(2, 0)], departAfter: day0 + 86_400 + Double(Fixture.t(8, 50))))
        #expect(monday.last?.rides == 2)
        #expect(tuesday.first?.rides == 1)
        #expect(tuesday.first?.arrive == day0 + 86_400 + Double(Fixture.t(9, 12)))
    }

    @Test func listsDeparturesSoonestFirstSkippingLinesThatEndHere() {
        let board = tt.departures(from: 1, after: Int(day0) + Fixture.t(9), limit: 2)
        #expect(board.map { tt.pkg.trips[$0.run.trip].tripId } == ["b1", "b2"])
    }

    @Test func buildsABoardInTheOnlineShape() throws {
        let info = try #require(OfflineStopBoard.board(tt, stop: 1, after: Int(day0) + Fixture.t(9)))
        #expect(info.departures.map(\.headsign) == ["East", "East"])
        #expect(info.departures.first?.realTime == false)
        #expect(OfflineStopBoard.findStop(tt, .init(feedId: "f", stopId: "s2")) == 2)
        #expect(OfflineStopBoard.findStop(tt, .init(feedId: "f", stopId: "nope")) == nil)
    }
}

struct OfflineTripsTests {
    private let region: OfflineTrips.Region = {
        let graph = StreetGraph(Fixture.plus)
        let timetable = Timetable(Fixture.timetable { Double($0) * 0.05 })
        return OfflineTrips.Region(id: "r", graph: graph, timetable: timetable, stopNodes: OfflineTrips.stopNodes(graph, timetable))
    }()

    @Test func plansATransitTripShapedLikeTheOnlinePlanner() throws {
        let departAfter = Date(timeIntervalSince1970: Double(Timetable.localMidnight("20261123", timeZone: Fixture.zone) + Fixture.t(8, 55)))
        let response = try #require(OfflineTrips.plan([region], .init(origin: Coordinates(lat: 0, lng: -0.0002), destination: Coordinates(lat: 0, lng: 0.1002),
                                                                     selectedMode: "transit", departAfter: departAfter)))
        let trips = response["trips"]?.arrayValue ?? []
        let transit = try #require(trips.first { ($0["trip"]?["segments"]?.arrayValue ?? []).contains { $0["mode"]?.stringValue == "transit" } })
        let segments = transit["trip"]?["segments"]?.arrayValue ?? []
        let ride = try #require(segments.first { $0["mode"]?.stringValue == "transit" })
        let route = ride["details"]?["transitDetails"]?["route"]
        #expect(route?["shortName"] == .string("A"))
        #expect(route?["type"] == .string("subway"))
        #expect(route?["color"] == .string("0039A6"))
        #expect(ride["geometry"]?.arrayValue?.first == .object(["lat": .number(0), "lng": .number(0)]))
        #expect(segments.first?["start"]?["type"] == .string("origin"))
        #expect(segments.last?["end"]?["type"] == .string("destination"))
        #expect(response["metadata"]?["providers"] == .array([.string("offline")]))
    }

    @Test func mapsIntoDirectionsTrips() throws {
        let departAfter = Date(timeIntervalSince1970: Double(Timetable.localMidnight("20261123", timeZone: Fixture.zone) + Fixture.t(8, 55)))
        let response = try #require(OfflineTrips.plan([region], .init(origin: Coordinates(lat: 0, lng: -0.0002), destination: Coordinates(lat: 0, lng: 0.1002),
                                                                     selectedMode: "transit", departAfter: departAfter)))
        let trips = TripResponse.tripsResponse(response, waypoints: []).trips
        #expect(!trips.isEmpty)
        #expect(trips.contains { $0.segments.contains { $0.mode == "transit" } })
    }

    @Test func findsNothingOutsideEverySavedArea() {
        let far = Coordinates(lat: 5, lng: 5)
        #expect(OfflineTrips.plan([region], .init(origin: far, destination: far, selectedMode: "walking", departAfter: .now)) == nil)
    }

    @Test func walksAndRidesWithTurnText() throws {
        let response = try #require(OfflineTrips.plan([region], .init(origin: Coordinates(lat: 0, lng: -0.0001), destination: Coordinates(lat: Fixture.d + 0.0001, lng: Fixture.d),
                                                                     selectedMode: "multi", departAfter: .now)))
        let worded = DirectionsService.worded(response)
        let modes = (worded["trips"]?.arrayValue ?? []).compactMap { $0["trip"]?["segments"]?.arrayValue?.first?["mode"]?.stringValue }
        #expect(Set(modes).isSuperset(of: ["walking", "biking"]))
        let text = worded["trips"]?.arrayValue?.first?["trip"]?["segments"]?.arrayValue?.first?["instructions"]?.arrayValue?.first?["text"]?.stringValue
        #expect(text?.isEmpty == false)
    }
}
