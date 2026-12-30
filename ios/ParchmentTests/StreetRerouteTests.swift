import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// Main St runs north from (0, 0) to (0, 1000) m and is the route. Parallel St runs beside it at x = 200, and 1st–4th St
/// join them every 200 m. 2nd St is one-way east; turning left from Parallel St onto 3rd St is banned.
enum CorridorFixture {
    private static let lat = 35.2271
    private static let lng = -80.8431

    static func at(_ x: Double, _ y: Double) -> Coordinates {
        Coordinates(lat: lat + y / 111_195, lng: lng + x / (111_195 * cos(lat * .pi / 180)))
    }

    /// Edge indexes: Main 0–4, Parallel 5–9, 1st–4th St 10–13.
    static let parallel400to600 = 7
    static let thirdSt = 12

    private static let ys: [Double] = [0, 200, 400, 600, 800, 1000]

    private static func flags(_ roadClass: Int, maxspeed: Int = 0, oneWay: Int = 0) -> Int {
        StreetFlags.car | oneWay | roadClass << StreetFlags.roadClassShift | maxspeed << StreetFlags.maxspeedShift
    }

    /// Nodes on a lat/lng lattice, delta-encoded as the package carries them.
    static func encode(_ points: [Coordinates]) -> [Int] {
        var out: [Int] = []
        var px = 0, py = 0
        for p in points {
            let x = Int((p.lng * 1e6).rounded()), y = Int((p.lat * 1e6).rounded())
            out += [x - px, y - py]
            (px, py) = (x, y)
        }
        return out
    }

    static func pkg(restrict: Bool = true) -> StreetsPackage {
        let n = ys.count
        let nodes = ys.map { at(0, $0) } + ys.map { at(200, $0) }
        var edges: [[Int]] = []
        for i in 0..<(n - 1) { edges.append([i, i + 1, 2000, flags(RoadClass.primary, maxspeed: 50), 0, 0]) }
        for i in 0..<(n - 1) { edges.append([n + i, n + i + 1, 2000, flags(RoadClass.residential), 1, 0]) }
        for i in 1...4 { edges.append([i, n + i, 2000, flags(RoadClass.residential, oneWay: i == 2 ? StreetFlags.carForwardOnly : 0), i + 1, 0]) }
        return StreetsPackage(version: 1, bounds: [lng - 0.01, lat - 0.01, lng + 0.01, lat + 0.02], nodes: encode(nodes), edges: edges.flatMap { $0 },
                              shapes: [], names: ["Main St", "Parallel St", "1st St", "2nd St", "3rd St", "4th St"], profile: "driving",
                              restrictions: restrict ? [parallel400to600, thirdSt, StreetFlags.restrictionNo] : [])
    }

    static let route = NavRoute([NavSegmentInput(mode: "driving", geometry: (0...100).map { at(0, Double($0) * 10) }, duration: 90)])
}

struct StreetRerouteTests {
    private func reroute(_ graph: StreetGraph, _ x: Double, _ y: Double, heading: Double) -> LocalReroute? {
        let route = CorridorFixture.route
        return StreetReroute.reroute(graph, LocalRerouteRequest(
            position: CorridorFixture.at(x, y), heading: heading, speed: 10, route: route, fromS: 150, toS: route.length,
            secondsAfter: { 90 * (route.length - $0) / route.length }, destination: CorridorFixture.at(0, 1000)
        ))
    }

    @Test func drivingKeepsToOneWayStreets() {
        let graph = StreetGraph(CorridorFixture.pkg())
        let second = 11
        #expect(graph.canTraverse(second, reverse: false, profile: .driving))
        #expect(!graph.canTraverse(second, reverse: true, profile: .driving))
    }

    @Test func turnRestrictionsBindOnlyTheBannedTurn() {
        let graph = StreetGraph(CorridorFixture.pkg())
        let via = graph.edgeTo[CorridorFixture.parallel400to600]
        #expect(!graph.turnAllowed(from: CorridorFixture.parallel400to600, via: via, to: CorridorFixture.thirdSt))
        #expect(graph.turnAllowed(from: CorridorFixture.parallel400to600, via: via, to: CorridorFixture.parallel400to600 + 1))
    }

    @Test func aWrongTurnOntoParallelStRejoinsAt4thStPastTheOneWayAndTheBannedLeft() throws {
        let result = try #require(reroute(StreetGraph(CorridorFixture.pkg()), 200, 300, heading: 0))
        #expect(abs(try #require(result.rejoinS) - 800) <= 5)
        #expect(result.maneuvers.map(\.streetName) == ["Parallel St", "4th St", nil])
        #expect(result.maneuvers.map(\.modifier) == [nil, "left", "right"])
        #expect(abs(result.distance - 700) <= 5)
    }

    @Test func withoutTheRestrictionItTurnsBackAt3rdSt() throws {
        let result = try #require(reroute(StreetGraph(CorridorFixture.pkg(restrict: false)), 200, 300, heading: 0))
        #expect(abs(try #require(result.rejoinS) - 600) <= 5)
    }

    @Test func headingSouthItRejoinsAheadBy1stStInsteadOfTurningRound() throws {
        let result = try #require(reroute(StreetGraph(CorridorFixture.pkg()), 200, 300, heading: 180))
        #expect(abs(try #require(result.rejoinS) - 200) <= 5)
        #expect(result.maneuvers.last?.modifier == "right")
        #expect(abs((result.points.first?.lat ?? 0) - CorridorFixture.at(200, 300).lat) < 1e-5)
    }

    /// A 6 km motorway with a node only at each end and at its one exit.
    @Test func findsTheMotorwayTheCarIsOnFarFromAnyJunction() throws {
        let points = [0.0, 6000, 9000].map { CorridorFixture.at(0, $0) }
        let flags = StreetFlags.car | StreetFlags.carForwardOnly | RoadClass.motorway << StreetFlags.roadClassShift
        let graph = StreetGraph(StreetsPackage(version: 1, bounds: [-81, 35, -80.5, 35.5], nodes: CorridorFixture.encode(points),
                                               edges: [0, 1, 60_000, flags, -1, 0, 1, 2, 30_000, flags, -1, 0], shapes: [], names: [], profile: "driving"))
        let middle = CorridorFixture.at(10, 3000)
        #expect(StreetReroute.reaches(graph, middle, metres: 150))
        #expect(!StreetReroute.reaches(graph, CorridorFixture.at(400, 3000), metres: 150))
        let route = NavRoute([NavSegmentInput(mode: "driving", geometry: [points[1], points[2]], duration: 100)])
        let length = route.length
        let result = try #require(StreetReroute.reroute(graph, LocalRerouteRequest(
            position: middle, heading: 0, speed: 30, route: route, fromS: 0, toS: length, secondsAfter: { 100 * (length - $0) / length }, destination: points[2]
        )))
        #expect(abs(result.distance - 3000) <= 20)
    }

    @Test func nothingWithinReachOfTheCorridorGivesNoLocalRoute() {
        #expect(reroute(StreetGraph(CorridorFixture.pkg()), 2000, 300, heading: 0) == nil)
    }

    @Test func drivingSpeedFollowsTheTaggedLimitElseTheRoadClass() {
        let graph = StreetGraph(CorridorFixture.pkg())
        #expect(abs(graph.driveSeconds(0) - 200 / (50 / 3.6)) < 0.01)
        #expect(abs(graph.driveSeconds(5) - 200 / (30 / 3.6)) < 0.01)
        #expect(StreetRouter.edgeSeconds(graph, 0, profile: .driving) == graph.driveSeconds(0))
    }

    @Test func aCorridorPackageDecodesItsProfileAndRestrictions() throws {
        let json = #"{"version":1,"bounds":[0,0,1,1],"nodes":[],"edges":[],"shapes":[],"names":[],"profile":"driving","restrictions":[1,2,0]}"#
        let pkg = try JSONDecoder().decode(StreetsPackage.self, from: Data(json.utf8))
        #expect(pkg.profile == "driving" && pkg.restrictions == [1, 2, 0])
        let area = try JSONDecoder().decode(StreetsPackage.self, from: Data(#"{"version":1,"bounds":[],"nodes":[],"edges":[],"shapes":[],"names":[]}"#.utf8))
        #expect(area.profile == nil && area.restrictions.isEmpty)
    }

    /// A 20 km by 2 km grid at 100 m blocks, about the 8.5 k edges a 20 km urban corridor carries.
    @Test func a20KmCorridorAnswersWellInsideAFrameBudget() throws {
        let cols = 21, rows = 201
        func node(_ c: Int, _ r: Int) -> Int { r * cols + c }
        let points = (0..<rows).flatMap { r in (0..<cols).map { c in CorridorFixture.at(Double(c) * 100 - 1000, Double(r) * 100) } }
        let flags = StreetFlags.car | RoadClass.residential << StreetFlags.roadClassShift
        var edges: [Int] = []
        for r in 0..<rows {
            for c in 0..<cols {
                if c + 1 < cols { edges += [node(c, r), node(c + 1, r), 1000, flags, -1, 0] }
                if r + 1 < rows { edges += [node(c, r), node(c, r + 1), 1000, flags, -1, 0] }
            }
        }
        let graph = StreetGraph(StreetsPackage(version: 1, bounds: [-81, 35, -80.5, 35.5], nodes: CorridorFixture.encode(points), edges: edges,
                                               shapes: [], names: [], profile: "driving"))
        let route = NavRoute([NavSegmentInput(mode: "driving", geometry: (0...2000).map { CorridorFixture.at(0, Double($0) * 10) }, duration: 1500)])
        let request = LocalRerouteRequest(position: CorridorFixture.at(250, 10_000), heading: 90, speed: 12, route: route, fromS: 10_000,
                                          toS: route.length, secondsAfter: { 1500 * (route.length - $0) / route.length },
                                          destination: CorridorFixture.at(0, 20_000))
        for _ in 0..<3 { _ = StreetReroute.reroute(graph, request) }
        var runs: [Double] = []
        for _ in 0..<5 {
            let started = DispatchTime.now().uptimeNanoseconds
            _ = try #require(StreetReroute.reroute(graph, request))
            runs.append(Double(DispatchTime.now().uptimeNanoseconds - started) / 1e6)
        }
        let median = runs.sorted()[2]
        print("corridor reroute on \(graph.edgeFrom.count) edges: median \(median) ms")
        #expect(median < 250, "median \(median) ms")
    }
}

struct StreetStructureTests {
    private let bridge: JSONValue = .object([
        "edge": .number(0), "kind": .string("bridge"), "startDistance": .number(20), "endDistance": .number(80),
        "profile": .array([.array([.number(20), .number(12), .null]), .array([.number(80), .number(24), .number(8)])]),
    ])

    @Test func reverseCutRetainsKnownHeightsOnly() throws {
        let cut = try #require(StreetGraph.traversed(bridge, from: 50, until: 90, offset: 3, reverse: true))
        #expect(cut["edge"] == nil)
        #expect(cut["startDistance"] == .number(13))
        #expect(cut["endDistance"] == .number(43))
        #expect(cut["profile"]?.arrayValue?.first == .array([.number(13), .number(24), .number(8)]))
        #expect(cut["profile"]?.arrayValue?.last == .array([.number(43), .number(18), .null]))
        #expect(StreetGraph.traversed(bridge, from: 80, until: 95, offset: 0) == nil)
    }

    @Test func reversedCorridorKeepsEdgeAlignment() throws {
        var pkg = CorridorFixture.pkg()
        let path = [StreetRouter.Step(edge: 0, reverse: true)]
        #expect(StreetGraph(pkg).pathStructures(path) == nil)
        pkg.structures = []
        #expect(StreetGraph(pkg).pathStructures(path) == [])
        pkg.structures = [bridge]
        let part = try #require(StreetGraph(pkg).pathStructures(path, approach: 5, trim: 10)?.first)
        let start = try #require(part["startDistance"]?.numberValue)
        let end = try #require(part["endDistance"]?.numberValue)
        #expect(abs(start - 115) < 0.2)
        #expect(abs(end - 175) < 0.2)
    }
}
