import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// `transit-bullets.test.ts`: each fixture is a station's labels and colours read out of a real Portolan build.
struct TransitBulletOrderTests {
    nonisolated private static let fixtures: [[(String, String)]] = [
        [("A", "0062CF"), ("C", "0062CF"), ("B", "EB6800"), ("D", "EB6800"), ("1", "D82233"), ("2", "D82233")],
        [("Blue", "00A1DE"), ("Brown", "62361B"), ("Green", "009B3A"), ("Orange", "F9461C"), ("Pink", "E27EA6"), ("Purple", "522398")],
        [("1", "F94F8E"), ("7", "E87511"), ("9", "512826")],
        [("Babylon Branch", "00985F"), ("City Terminal Zone", "4D5357"), ("Danbury", "EE0034"), ("New Canaan", "EE0034"),
         ("New Haven", "EE0034"), ("Far Rockaway Branch", "6E3219"), ("Harlem", "0039A6"), ("Hempstead Branch", "CE8E00"),
         ("Hudson", "009B3A"), ("Long Beach Branch", "FF6319"), ("Port Jefferson Branch", "006EC7"),
         ("Port Washington Branch", "C60C30"), ("Ronkonkoma Branch", "A626AA"), ("West Hempstead Branch", "00A1DE")],
        [("丸ノ内線", "f62e36"), ("日比谷線", "b5b5ac"), ("銀座線", "ff9500")],
    ]

    private func shuffled<T>(_ xs: [T], seed: Int) -> [T] {
        var out = xs
        var s = seed
        for i in stride(from: out.count - 1, to: 0, by: -1) {
            s = (s &* 1_103_515_245 &+ 12345) & 0x7fff_ffff
            out.swapAt(i, s % (i + 1))
        }
        return out
    }

    private func labels(_ routes: [TransitBullets.Route], _ policy: TransitBullets.Order = .color) -> [String] {
        TransitBullets.order(routes, policy: policy) { $0 }.map(\.label)
    }

    @Test(arguments: fixtures.indices)
    func matchesWhatPortolanBuilt(index: Int) {
        let order = Self.fixtures[index]
        let routes = order.map { TransitBullets.Route(label: $0.0, color: $0.1) }
        for seed in [1, 2, 3, 7, 11] {
            #expect(labels(shuffled(routes, seed: seed)) == order.map(\.0))
        }
    }

    @Test func hashAndCaseDoNotSplitAColour() {
        #expect(labels([.init(label: "C", color: "#0062cf"), .init(label: "1", color: "D82233"), .init(label: "A", color: "0062CF")])
            == ["A", "C", "1"])
    }

    @Test func uncolouredRoutesFormOneGroup() {
        #expect(labels([.init(label: "10"), .init(label: "B"), .init(label: "2")]) == ["2", "10", "B"])
    }

    private let policies: [TransitBullets.Route] = [
        .init(label: "B", color: "ff0000", sortOrder: 3, id: "b"),
        .init(label: "10", color: "00ff00", sortOrder: 1, id: "j"),
        .init(label: "2", color: "0000ff", id: "c"),
    ]

    @Test func feedAndNaturalPolicies() {
        #expect(labels(policies, .feed) == ["10", "B", "2"])
        #expect(labels(policies, .natural) == ["2", "10", "B"])
    }

    @Test func equalKeysFallBackToTheId() {
        let same: [TransitBullets.Route] = [.init(label: "X", color: "aaaaaa", id: "z"), .init(label: "X", color: "aaaaaa", id: "a")]
        #expect(TransitBullets.order(same) { $0 }.map(\.id) == ["a", "z"])
    }

    @Test func comparators() {
        #expect(TransitBullets.naturalCmp("2", "10") < 0)
        #expect(TransitBullets.naturalCmp("7", "A") < 0)
        #expect(TransitBullets.naturalCmp("7X", "10") > 0)
        #expect(TransitBullets.lettersFirstCmp("A", "1") < 0)
        #expect(TransitBullets.lettersFirstCmp("1", "A") > 0)
        #expect(TransitBullets.lettersFirstCmp("1", "2") < 0)
    }
}

struct TransitBulletStyleTests {
    @Test func glyphColour() {
        #expect(TransitBullets.textColor("FCCC0A") == "#111111")
        #expect(TransitBullets.textColor("0039A6") == "#ffffff")
        #expect(TransitBullets.textColor("FCCC0A", curated: "#003300") == "#003300")
        #expect(TransitBullets.textColor("FCCC0A", curated: "nonsense") == "#111111")
        #expect(TransitBullets.luma("ffffff") > 160)
    }

    @Test func absentColourIsPortolansGrey() {
        #expect(TransitBullets.hex(nil) == "888888")
        #expect(TransitBullets.hex("#abc") == "888888")
    }

    @Test func angularOutlinesAreClippedAndRectanglesRounded() {
        let diamond = TransitBullets.geometry(.diamond, compact: true, height: 22)
        #expect(diamond.isClipped)
        #expect(diamond.minWidth == 31)
        let square = TransitBullets.geometry(.square, compact: true, height: 22)
        #expect(!square.isClipped && square.corners == .all(0))
        #expect(TransitBullets.geometry(.notch, compact: true, height: 22).corners == .topTrailing(9.4))
    }

    @Test func circleBecomesAPillForAWord() {
        #expect(TransitBullets.geometry(.circle, compact: true, height: 22).corners == .capsule)
        #expect(TransitBullets.geometry(.circle, compact: false, height: 22).corners == .all(5.5))
        #expect(TransitBullets.isCompact("7X") && !TransitBullets.isCompact("Red"))
    }

    @Test func triangleIsTallerWithItsGlyphsLower() {
        let triangle = TransitBullets.geometry(.triangle, compact: true, height: 22)
        #expect(triangle.height == 25)
        #expect(triangle.textShift > 0)
    }

    @Test func unknownShapeIsACircle() {
        #expect(TransitBullets.Shape(curated: "star") == .circle)
        #expect(TransitBullets.Shape(curated: nil) == .circle)
        #expect(TransitBullets.Shape(curated: "notch") == .notch)
    }
}

/// `route-type.test.ts` and `portolan-class.ts`.
struct RouteTypeTests {
    @Test func bulletLabel() {
        #expect(RouteType.bulletLabel(shortName: "6", longName: "Lexington Av Local", type: .gtfs(1)) == "6")
        #expect(RouteType.bulletLabel(shortName: "", longName: "Roosevelt Island Aerial Tramway", type: .gtfs(5)) == "Tram")
        #expect(RouteType.bulletLabel(shortName: nil, longName: "RW", type: .gtfs(4)) == "RW")
        #expect(RouteType.bulletLabel(shortName: nil, longName: "South Brooklyn", type: .gtfs(4)) == "Ferry")
        #expect(RouteType.bulletLabel(shortName: "   ", longName: "East River", type: .gtfs(4)) == "Ferry")
        #expect(RouteType.bulletLabel(shortName: nil, longName: nil, type: .gtfs(99)) == "Vehicle")
    }

    @Test(arguments: [(0, "tram"), (1, "subway"), (2, "rail"), (3, "bus"), (4, "ferry"), (5, "tram"), (6, "tram"), (7, "tram"),
                      (401, "subway"), (109, "rail"), (711, "bus"), (1200, "ferry"), (11, "bus"), (12, "rail"), (99, "vehicle")])
    func keyOfGtfsType(type: Int, key: String) {
        #expect(RouteType.key(.gtfs(type)) == key)
    }

    @Test func keyOfPlannerTypes() {
        let expected = ["tram": "tram", "subway": "subway", "rail": "rail", "bus": "bus", "ferry": "ferry", "cable_tram": "tram",
                        "aerial_lift": "tram", "funicular": "tram", "trolleybus": "bus", "monorail": "rail"]
        for (planner, key) in expected { #expect(RouteType.key(.planner(planner)) == key) }
        #expect(RouteType.key(nil) == "vehicle")
    }

    @Test(arguments: [(0, "tram"), (1, "subway"), (2, "rail"), (3, "bus"), (4, "ferry"), (11, "trolleybus"), (12, "monorail"),
                      (109, "rail"), (401, "subway"), (1300, "aerial_lift")])
    func plannerType(type: Int, name: String) {
        #expect(RouteType.plannerType(type) == name)
    }

    @Test func portolanClass() {
        #expect(RouteType.portolanClass(.gtfs(1)) == "metro")
        #expect(RouteType.portolanClass(.gtfs(109)) == "regional")
        #expect(RouteType.portolanClass(.gtfs(405)) == "monorail")
        #expect(RouteType.portolanClass(.planner("subway")) == "metro")
        #expect(RouteType.portolanClass(.gtfs(1600)) == nil)
        #expect(RouteType.portolanClass(nil) == nil)
    }
}

/// `portolan-bullets.service.test.ts` and `portolan-stops.service.test.ts`.
struct PortolanBulletsTests {
    private static let nyc = PortolanIndexEntry(feed: "northeast-corridor", bounds: [-75.8, 39.3, -71.9, 42.2], maxzoom: 18)
    private static let subway = PortolanIndexEntry(feed: "mta-subway", bounds: [-74.26, 40.49, -73.7, 40.92], maxzoom: 18)
    private static let mexico = PortolanIndexEntry(feed: "mexico", bounds: [-99.4, 19.1, -98.9, 19.6], maxzoom: 18)
    private let regions = [nyc, subway, mexico]
    private let brooklyn = (40.68, -73.98)
    private let cdmx = (19.43, -99.13)

    private func bullet(_ id: String, at point: (Double, Double), _ indexes: [String: PortolanBullets.RouteIndex?],
                        type: RouteType.Value? = nil, regions: [PortolanIndexEntry]? = nil) -> PortolanBullet? {
        PortolanBullets.bullet(routeId: id, feeds: PortolanBullets.feeds(at: point.0, point.1, regions: regions ?? self.regions),
                               indexes: indexes, routeType: type)
    }

    @Test func tightestCoveringFeedFirst() {
        #expect(PortolanBullets.feeds(at: brooklyn.0, brooklyn.1, regions: regions) == ["mta-subway", "northeast-corridor"])
        #expect(PortolanBullets.feeds(at: -33.86, 151.2, regions: regions).isEmpty)
    }

    @Test func curatedBulletIsTheMapsShapeColourAndLabel() {
        let notch = PortolanBullet(label: "2", color: "0071C1", shape: "notch", mode: "metro")
        #expect(bullet("B_CMX0200L2", at: cdmx, ["mexico": ["B_CMX0200L2": notch]]) == notch)
        #expect(bullet("B_CMX0200L2", at: brooklyn, ["mexico": ["B_CMX0200L2": notch]]) == nil)
    }

    @Test func groupPrefixTightestFeedAndExactId() {
        #expect(bullet("2", at: brooklyn, ["northeast-corridor": ["f3:2": .init(label: "2", color: "D82233")]])?.color == "D82233")
        #expect(bullet("2", at: brooklyn, ["northeast-corridor": ["f3:2": .init(label: "2", color: "AAAAAA")],
                                           "mta-subway": ["2": .init(label: "2", color: "D82233")]])?.color == "D82233")
        #expect(bullet("2", at: brooklyn, ["mta-subway": ["f9:2": .init(label: "wrong"), "2": .init(label: "2")]])?.label == "2")
    }

    @Test func missingRoutesAndIndexes() {
        #expect(bullet("B62", at: brooklyn, ["mta-subway": ["2": .init(label: "2")]]) == nil)
        #expect(bullet("", at: brooklyn, ["mta-subway": ["2": .init(label: "2")]]) == nil)
        #expect(bullet("2", at: brooklyn, ["mta-subway": PortolanBullets.RouteIndex?.none, "northeast-corridor": ["f3:2": .init(label: "2", color: "D82233")]])?
            .color == "D82233")
    }

    @Test func modeTellsTwoAgenciesApart() {
        let lirr: [String: PortolanBullets.RouteIndex?] = ["northeast-corridor": [
            "f1:4": .init(label: "Ronkonkoma Branch", color: "A626AA", mode: "regional"),
            "f1:6": .init(label: "Long Beach Branch", color: "FF6319", mode: "regional"),
        ]]
        #expect(bullet("4", at: brooklyn, lirr, type: .gtfs(1), regions: [Self.nyc]) == nil)
        #expect(bullet("4", at: brooklyn, lirr, type: .gtfs(2), regions: [Self.nyc])?.label == "Ronkonkoma Branch")
        #expect(bullet("6", at: brooklyn, lirr, type: .gtfs(109), regions: [Self.nyc])?.label == "Long Beach Branch")
        #expect(bullet("4", at: brooklyn, lirr, regions: [Self.nyc])?.label == "Ronkonkoma Branch")
        #expect(bullet("4", at: brooklyn, ["northeast-corridor": ["4": .init(label: "4", color: "00933C")]], type: .gtfs(1),
                       regions: [Self.nyc])?.label == "4")
    }

    @Test func nameMustAgreeAcrossAgencies() {
        let index: [String: PortolanBullets.RouteIndex?] = ["northeast-corridor": [
            "f1:2": .init(label: "Hempstead Branch", mode: "regional"), "f2:2": .init(label: "Harlem", mode: "regional"),
        ]]
        let feeds = ["northeast-corridor"]
        #expect(PortolanBullets.bullet(routeId: "2", feeds: feeds, indexes: index, routeType: .gtfs(2), names: ["Harlem"])?.label == "Harlem")
        #expect(PortolanBullets.bullet(routeId: "2", feeds: feeds, indexes: index, routeType: .gtfs(2), names: ["Other"]) == nil)
    }

    @Test func aNumberedTrainTakesItsLineByLongName() {
        let index = BulletIndex(regions: [Self.nyc], routes: ["northeast-corridor": [
            "f1:3": .init(label: "Oyster Bay Branch", color: "00AF3F", mode: "regional"),
            "f2:3": .init(label: "New Haven", color: "EE0034", mode: "regional"),
        ]])
        let train = TransitDeparture.Route(id: "3", shortName: "6502", longName: "New Haven", color: "EE0034", type: 2)
        #expect(index.bullet(train, at: Coordinates(lat: 40.7527, lng: -73.9772)) == LineBullet(label: "New Haven", color: "EE0034"))
    }

    @Test func aNumberedTrainCountsDownUnderItsLine() {
        let index: [String: PortolanBullets.RouteIndex?] = ["northeast-corridor": [
            "f1:3": .init(label: "Oyster Bay Branch", color: "00AF3F", mode: "regional"),
            "f2:3": .init(label: "New Haven", color: "EE0034", shape: "rounded", mode: "regional"),
        ]]
        let train = TransitDeparture.Route(id: "3", shortName: "6502", longName: "New Haven", color: "0039A6", textColor: "FFFFFF", type: 2)
        let curated = PortolanBullets.bullet(routeId: train.id, feeds: ["northeast-corridor"], indexes: index, routeType: .gtfs(2),
                                             names: [train.shortName, train.longName])
        #expect(ActivityLine(train, curated: curated) == ActivityLine(name: "New Haven", color: "EE0034", mode: "2", shape: "rounded"))
        #expect(ActivityLine(train, curated: nil) == ActivityLine(name: "6502", color: "0039A6", textColor: "FFFFFF", mode: "2"))
    }

    @Test func osmForStop() {
        let nyc = PortolanIndexEntry(feed: "nyc-subway", bounds: [-74.3, 40.5, -73.6, 40.95], maxzoom: 16)
        let stops: [String: PortolanBullets.StopIndex?] = ["nyc-subway": [
            "f-dr5r-nyctsubway:M21": "node/2052618392", "f-dr5r-nyctsubway:A36": "node/7218038804",
        ]]
        let feeds = PortolanBullets.feeds(at: 40.7132, -74.0034, regions: [nyc])
        #expect(PortolanBullets.osm(feedOnestopId: "f-dr5r-nyctsubway", stopId: "M21", feeds: feeds, indexes: stops) == "node/2052618392")
        #expect(PortolanBullets.osm(feedOnestopId: "f-dr5r-nyctsubway", stopId: "A36", feeds: feeds, indexes: stops) == "node/7218038804")
        #expect(PortolanBullets.osm(feedOnestopId: "f-rioc~nyc", stopId: "2437315", feeds: feeds, indexes: stops) == nil)
        #expect(PortolanBullets.osm(feedOnestopId: nil, stopId: "M21", feeds: feeds, indexes: stops) == nil)
        #expect(PortolanBullets.osm(feedOnestopId: "f-dr5r-nyctsubway", stopId: "M21", feeds: feeds, indexes: ["nyc-subway": PortolanBullets.StopIndex?.none]) == nil)
        #expect(PlaceRoute.stationRoute(osm: "node/7218038804") == .place(type: "node", id: "7218038804", query: PlaceQuery(complex: true)))
        #expect(PlaceRoute.stationRoute(osm: nil) == nil)
    }
}

/// `withCuratedLineColors`, on a Charlotte trip.
struct CuratedTripColorTests {
    private let charlotte: [String: PortolanBullets.RouteIndex?] = ["charlotte-region": [
        "501": .init(label: "Blue", color: "0067B1", mode: "tram"), "510": .init(label: "Gold", color: "CBA052", mode: "tram"),
    ]]
    private let regions = [PortolanIndexEntry(feed: "charlotte-region", bounds: [-81, 35, -80.6, 35.4], maxzoom: 18)]

    private func trip(type: String = "tram", routeId: String = "cats_501", color: String = "00933C", options: String = "") throws -> TripOption {
        let details = #"{"shortName":"501","color":"\#(color)","textColor":"FFFFFF","route":{"id":"\#(routeId)","type":"\#(type)"},"#
            + #""departureStop":{"name":"CTC","location":{"lat":35.22,"lng":-80.84}}\#(options)}"#
        let candidate = """
        {"rank":1,"trip":{"requestId":"r","segments":[{"mode":"walking","startTime":"2026-10-25T12:00:00Z","endTime":"2026-10-25T12:05:00Z",\
        "duration":300,"distance":300,"geometry":[]},{"mode":"transit","startTime":"2026-10-25T12:05:00Z",\
        "endTime":"2026-10-25T12:15:00Z","duration":600,"distance":5000,"geometry":[],"details":{"transitDetails":\(details)}}],\
        "tripStats":{"totalDuration":900,"totalDistance":5300},"earliestStartTime":"2026-10-25T12:00:00Z","latestEndTime":"2026-10-25T12:15:00Z"}}
        """
        return TripResponse.mapCandidate(try #require(try JSONValue(text: candidate).objectValue), index: 0)
    }

    private func curated(_ trip: TripOption) -> TripOption {
        PortolanBullets.curatedColors(trip) { id, at, type, name in
            PortolanBullets.bullet(routeId: id, feeds: PortolanBullets.feeds(at: at.lat, at.lng, regions: regions),
                                   indexes: charlotte, routeType: type, names: [name])
        }
    }

    @Test func curatedColourReplacesTheFeedsAndKeepsItsName() throws {
        let ride = try #require(curated(try trip()).segments.last)
        #expect(ride.lineName == "501")
        #expect(ride.lineColor == "0067B1")
        #expect(ride.lineTextColor == nil)
    }

    @Test func interchangeableRoutesAreColouredOnTheirOwn() throws {
        let options = #","routeOptions":[{"id":"cats_501","shortName":"501"},{"id":"cats_510","shortName":"510"},"#
            + #"{"id":"cats_7","shortName":"7","color":"123456"}]"#
        let ride = try #require(curated(try trip(options: options)).segments.last)
        #expect(LegDetail(ride).routeOptions.map(\.color) == ["0067B1", "CBA052", "123456"])
    }

    @Test func onlyTheCuratedModeMatchesAndWalksStay() throws {
        let original = try trip(type: "bus")
        let result = curated(original)
        #expect(result.segments.last?.lineColor == "00933C")
        #expect(result.segments.first == original.segments.first)
        #expect(curated(try trip(routeId: "cats_7", color: "123456")).segments.last?.lineColor == "123456")
    }
}

/// `transit-route-recent.test.ts`.
struct TransitRouteRecentTests {
    private let route = TransitRouteDetail(feedId: "f-nyc", routeId: "Q", routeShortName: "Q", routeLongName: "Broadway Express",
                                           routeColor: "FCCC0A", routeTextColor: "000000", routeType: 1,
                                           agencyName: "MTA New York City Transit")

    @Test func sharesTheSearchHitIdAndRoutesBackToTheLine() {
        var line = route
        line.routeId = "MTA:Q"
        let entry = TransitRouteRecent.entry(line)
        #expect(entry.id == "transit-route/f-nyc:MTA:Q")
        #expect(PlaceRoute.route(for: entry.id) == .transitRoute(feedId: "f-nyc", routeId: "MTA:Q"))
    }

    @Test func wearsTheBulletTitledByItsLongName() {
        let entry = TransitRouteRecent.entry(route)
        #expect(entry.title == "Broadway Express")
        #expect(entry.subtitle == "MTA New York City Transit")
        #expect(entry.bullet == RecentBullet(label: "Q", color: "FCCC0A", textColor: "000000"))
        #expect(entry.isTransitLine)
    }

    @Test func withoutAShortNameTakesAModeIcon() {
        var ferry = route
        ferry.routeShortName = nil
        ferry.routeLongName = "Staten Island Ferry"
        ferry.routeType = 4
        let entry = TransitRouteRecent.entry(ferry)
        #expect(entry.bullet == nil)
        #expect(entry.icon == "Ship")
        #expect(entry.title == "Staten Island Ferry")
    }
}
