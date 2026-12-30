import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// A wrong turn onto 1st St on `CorridorFixture`'s Main St drive, timed from the turn to a local route.
@MainActor
struct CorridorRerouteTests {
    private let main = (0...100).map { CorridorFixture.at(0, Double($0) * 10) }

    private var segment: TimelineSegment {
        let instructions: [JSONValue] = [step("start", main[0], 1000, "Main St"), step("destination", main[main.count - 1], 0, nil)]
        return GuidanceFixtures.segment("driving", geometry: main, distance: 1000, duration: 90, raw: [
            "instructions": .array(instructions),
            "edgeSegments": .array([.object(["startDistance": .number(0), "endDistance": .number(1000), "speedLimit": .number(40)])]),
        ])
    }

    private func step(_ type: String, _ at: Coordinates, _ distance: Double, _ street: String?) -> JSONValue {
        var o: [String: JSONValue] = ["type": .string(type), "text": .string(""), "distance": .number(distance),
                                      "coordinate": .object(["lat": .number(at.lat), "lng": .number(at.lng)])]
        if let street { o["streetName"] = .string(street) }
        return .object(o)
    }

    private final class Requests {
        var count = 0
    }

    private func loaded(_ pkg: StreetsPackage?, requests: Requests = Requests()) async throws -> TripCorridor {
        let corridor = TripCorridor { _ in
            requests.count += 1
            return pkg
        }
        corridor.follow(NavRoute([NavSegmentInput(segment)]), s: 0)
        for _ in 0..<200 where corridor.graph == nil && (pkg != nil || requests.count == 0) { try await Task.sleep(for: .milliseconds(10)) }
        return corridor
    }

    /// Drives Main St to 1st St, turns right onto it, and counts seconds until a local route replaces the old one.
    private func secondsToLocalRoute(_ corridor: TripCorridor) async -> (seconds: Int, route: NavRoute)? {
        let segment = segment
        let route = NavRoute([NavSegmentInput(segment)])
        let engine = GuidanceEngine(route)
        var t = 0.0
        var y = 0.0
        while y < 200 {
            t += 1
            engine.pushFix(Fix(t: t, position: CorridorFixture.at(0, y), accuracy: 5, speed: 11, heading: 0))
            y += 11
        }
        for second in 1...20 {
            t += 1
            let fix = Fix(t: t, position: CorridorFixture.at(Double(second) * 11, 200), accuracy: 5, speed: 11, heading: 90)
            engine.pushFix(fix)
            guard engine.isOffRoute, let puck = engine.sample(t) else { continue }
            guard let patch = await CorridorReroute.patch(route: route, index: 0, segment: segment, fromS: puck.s, fix: fix, destination: main[main.count - 1],
                                                    translate: { key, _ in key }, reroute: corridor.reroute) else { return nil }
            let spliced = Reroute.splice([segment], replaced: 0, fresh: patch)
            return (second, NavRoute(spliced.map(NavSegmentInput.init)))
        }
        return nil
    }

    @Test func aDriveFetchesItsCorridorOnce() async throws {
        let requests = Requests()
        let corridor = try await loaded(CorridorFixture.pkg(), requests: requests)
        corridor.follow(NavRoute([NavSegmentInput(segment)]), s: 0)
        try await Task.sleep(for: .milliseconds(50))
        #expect(requests.count == 1)
        #expect(corridor.graph != nil)
    }

    @Test func aWrongTurnGetsACorridorRouteWithin4sWithNoConnection() async throws {
        let corridor = try await loaded(CorridorFixture.pkg())
        let result = try #require(await secondsToLocalRoute(corridor))
        #expect(result.seconds <= 4, "took \(result.seconds) s")
        #expect(result.route.steps.map(\.instruction.streetName) == ["1st St", "Parallel St", "4th St", "Main St", nil])
    }

    @Test func withoutACorridorTheWrongTurnWaitsForTheServer() async throws {
        let corridor = try await loaded(nil)
        #expect(await secondsToLocalRoute(corridor) == nil)
    }

    @Test func aLocalRouteKeepsTheOldSpeedLimitsPastTheRejoin() async throws {
        let corridor = try await loaded(CorridorFixture.pkg())
        let route = try #require(await secondsToLocalRoute(corridor)).route
        #expect(route.edge(at: route.length - 50)?.speedLimit == 40)
        #expect(route.edge(at: 50)?.speedLimit == nil)
    }

    @Test func aMissingCorridorIsAskedForLessAndLessOften() async throws {
        let requests = Requests()
        let corridor = try await loaded(nil, requests: requests)
        let route = NavRoute([NavSegmentInput(segment)])
        for _ in 0..<20 {
            corridor.follow(route, s: 0)
            try await Task.sleep(for: .milliseconds(20))
        }
        #expect((2...6).contains(requests.count), "\(requests.count)")
    }
}
