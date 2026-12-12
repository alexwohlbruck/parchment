import Foundation
import Testing
@testable import ParchmentKit

private let origin = Coordinates(lat: 35.25, lng: -80.81)

/// Points every 10 m along legs of (bearing, metres), wobbling a metre either side as GPS does.
private func walk(_ legs: [(Double, Double)]) -> [Coordinates] {
    var points = [origin], cursor = origin, n = 0
    for (bearing, metres) in legs {
        for _ in 0..<Int(metres / 10) {
            cursor = Geodesy.offset(cursor, meters: 10, headingDeg: bearing)
            points.append(Geodesy.offset(cursor, meters: n % 2 == 0 ? 1 : -1, headingDeg: bearing + 90))
            n += 1
        }
    }
    return points
}

struct WatchMapStyleTests {
    let all = ["watch-light", "watch-dark", "outdoors-light", "outdoors-dark", "outdoors-light-ft", "outdoors-dark-ft"]

    @Test func outdoorsPicksTheFeetCopyForImperialUnits() {
        #expect(WatchMapStyle.outdoors.variant(in: all, dark: true, imperial: true, standard: "watch-dark") == "outdoors-dark-ft")
        #expect(WatchMapStyle.outdoors.variant(in: all, dark: false, imperial: false, standard: "watch-light") == "outdoors-light")
    }

    @Test func missingVariantsFallBackToMetricThenTheStandardMap() {
        #expect(WatchMapStyle.outdoors.variant(in: ["watch-dark", "outdoors-dark"], dark: true, imperial: true, standard: "watch-dark") == "outdoors-dark")
        #expect(WatchMapStyle.outdoors.variant(in: ["watch-dark"], dark: true, imperial: false, standard: "watch-dark") == "watch-dark")
        #expect(WatchMapStyle.standard.variant(in: all, dark: true, imperial: true, standard: "watch-dark") == "watch-dark")
    }
}

struct RouteElevationTests {
    let hill = RouteElevation(distances: [0, 100, 200, 300], elevations: [100, 140, 180, 120], ascent: 80, descent: 60)

    @Test func heightsBetweenSamplesAreInterpolated() {
        #expect(hill.elevation(at: 150) == 160)
        #expect(hill.elevation(at: 900) == 120)
    }

    @Test func theTopIsAheadUntilItsReached() {
        #expect(hill.toTop(from: 50) == 150)
        #expect(hill.toTop(from: 200) == nil)
        #expect(hill.toTop(from: 250) == nil)
    }

    @Test func theWayBackSwapsClimbAndDrop() {
        let back = hill.reversed
        #expect(back.distances == [0, 100, 200, 300])
        #expect(back.elevations == [120, 180, 140, 100])
        #expect(back.ascent == 60 && back.descent == 80)
    }

    @Test func noiseUnder3mDoesntCountAsClimbing() {
        let climb = RouteElevation.climb([100, 101, 99, 102, 105, 110])
        #expect(climb.ascent == 10 && climb.descent == 0)
    }

    @Test func aLongRecordingIsSampledToAtMost200Heights() throws {
        let line = walk([(0, 3000)])
        let profile = try #require(RouteElevation.sampled(line.enumerated().map { ($1, Double($0) * 0.5) }))
        #expect(profile.distances.count == 200)
        #expect(abs(profile.ascent - 150) < 1)
        #expect(profile.distances.last == profile.length)
    }

    @Test func theDirectionsResponseDecodes() throws {
        let json = #"{"distances":[0,50],"elevations":[210.5,214],"ascent":3.5,"descent":0}"#
        let profile = try JSONDecoder().decode(RouteElevation.self, from: Data(json.utf8))
        #expect(profile.highest == 214 && profile.lowest == 210.5 && !profile.isEmpty)
    }
}

struct BacktrackTests {
    private func fix(_ point: Coordinates, _ t: Double, altitude: Double? = nil) -> BacktrackFix {
        BacktrackFix(lat: point.lat, lng: point.lng, altitude: altitude, t: t)
    }

    @Test func aFixIsKeptEvery5sOnceItHasMoved10m() {
        var path = BacktrackPath(startedAt: 0)
        let kept1 = path.record(fix(origin, 0), accuracy: 5)
        #expect(kept1)
        let far = Geodesy.offset(origin, meters: 20, headingDeg: 0)
        let kept2 = path.record(fix(far, 3), accuracy: 5)
        #expect(!kept2)
        let kept3 = path.record(fix(Geodesy.offset(origin, meters: 4, headingDeg: 0), 6), accuracy: 5)
        #expect(!kept3)
        let kept4 = path.record(fix(far, 6), accuracy: 80)
        #expect(!kept4)
        let kept5 = path.record(fix(far, 6), accuracy: 5)
        #expect(kept5)
        #expect(path.fixes.count == 2)
    }

    @Test func aStoppedRecordingExpiresAfter24Hours() {
        var stopped = BacktrackPath(startedAt: 0)
        stopped.stoppedAt = 1000
        #expect(!stopped.isExpired(now: 1000 + BacktrackPath.keepFor - 1))
        #expect(stopped.isExpired(now: 1000 + BacktrackPath.keepFor))
        #expect(!BacktrackPath(startedAt: 0).isExpired(now: .greatestFiniteMagnitude))
        let keptAfterStop = stopped.record(fix(origin, 2000), accuracy: 5)
        #expect(!keptAfterStop)
    }

    @Test func simplifyingDropsTheWobbleButKeepsTheCorner() {
        let line = walk([(0, 200), (90, 150)])
        let simple = Backtrack.simplify(line)
        #expect((3...6).contains(simple.count))
        #expect(abs(Backtrack.length(line) - Backtrack.length(simple)) < 10)
    }

    @Test func theWayBackTurnsLeftWhereTheWalkTurnedRight() {
        let walked = walk([(0, 200), (90, 150)])
        var path = BacktrackPath(startedAt: 0)
        path.fixes = walked.enumerated().map { fix($1, Double($0) * 6) }
        let back = path.retrace
        #expect(back.first == walked.last && back.last == walked.first)
        let bends = Backtrack.bends(back)
        #expect(bends.count == 1)
        #expect(bends.first?.modifier == "left")
    }

    @Test func theRetraceGuidesAStartEachBendAndTheEnd() {
        let back = Backtrack.simplify(walk([(0, 200), (90, 150), (0, 100)]).reversed())
        let segment = Backtrack.segment(back, id: "backtrack") { "w:\($0)" }
        let route = NavRoute([NavSegmentInput(segment)])
        #expect(route.steps.map(\.instruction.type) == ["start", "turn", "turn", "destination"])
        #expect(route.steps.map(\.instruction.text) == ["w:straight", "w:right", "w:left", "w:arrive"])
        #expect(abs(route.steps.reduce(0) { $0 + $1.instruction.distance } - Backtrack.length(back)) < 1e-6)
    }

    @Test func gentleCurvesUnder45DegreesAreNotTurns() {
        #expect(Backtrack.bends(walk([(0, 100), (30, 100), (60, 100)])).isEmpty)
        #expect(Backtrack.bends(walk([(0, 100), (160, 100)])).map(\.modifier) == ["sharp-right"])
    }

    @Test func theWayBackCarriesTheWalksHeightsReversed() throws {
        let walked = walk([(0, 200)])
        var path = BacktrackPath(startedAt: 0)
        path.fixes = walked.enumerated().map { fix($1, Double($0) * 6, altitude: 100 + Double($0)) }
        let profile = try #require(path.retraceProfile)
        #expect(abs(profile.elevations[0] - 120) < 1e-6)
        #expect(abs(profile.descent - 20) < 1e-6)
        path.fixes[0].altitude = nil
        #expect(path.retraceProfile == nil)
    }
}

struct MarkedLocationsTests {
    @Test func theNewestComesFirstAndThe51stPushesOutTheOldest() {
        var list: [MarkedLocation] = []
        for n in 0...50 { list = MarkedLocations.adding(MarkedLocation(id: "m\(n)", lat: 0, lng: 0, createdAt: Int64(n)), to: list) }
        #expect(list.count == MarkedLocations.limit)
        #expect(list.first?.id == "m50")
        #expect(!list.contains { $0.id == "m0" })
        #expect(MarkedLocations.adding(list[list.count - 1], to: list).count == 50)
    }

    @Test func coordinatesReadWithHemispheres() {
        #expect(MarkedLocations.coordinateText(Coordinates(lat: 40.7128, lng: -74.006)) == "40.7128° N, 74.0060° W")
    }

    @Test func theCommandCarriesOnlyTheMarkedPoint() throws {
        let marked = MarkedLocation(id: "m1", lat: 35.2, lng: -80.8, elevation: 210, createdAt: 1)
        let decoded = try JSONDecoder().decode(WatchCommand.self, from: JSONEncoder().encode(WatchCommand.addMarkedLocation(marked)))
        #expect(decoded == .addMarkedLocation(marked))
    }
}

struct OutdoorsTripTests {
    private func walk(_ edges: [(Double, Double, String)]) -> NavRoute {
        let line = GuidanceFixtures.polyline([(0, edges.last?.1 ?? 0)])
        let raw: [String: JSONValue] = ["edgeSegments": .array(edges.map { start, end, road in
            .object(["startDistance": .number(start), "endDistance": .number(end), "roadClass": .string(road)])
        })]
        return NavRoute([NavSegmentInput(GuidanceFixtures.segment("walking", geometry: line, distance: edges.last?.1 ?? 0, raw: raw))])
    }

    @Test func aWalkMostlyOnPathsAndTracksSwitchesToOutdoors() {
        #expect(WatchMapStyle.forTrip(walk([(0, 100, "residential"), (100, 400, "path"), (400, 600, "track")])) == .outdoors)
        #expect(WatchMapStyle.forTrip(walk([(0, 400, "residential"), (400, 600, "path")])) == nil)
    }

    @Test func aTrailReadsItsLengthAndClimb() {
        #expect(WatchSearchService.trailText(length: 4200, ascent: 320, units: .metric) == DistanceFormat.format(meters: 4200, units: .metric) + " · ↑ 320 m")
        #expect(WatchSearchService.trailText(length: 6500, ascent: nil, units: .metric) == DistanceFormat.format(meters: 6500, units: .metric))
        #expect(WatchSearchService.trailText(length: nil, ascent: nil, units: .metric).isEmpty)
    }
}
