import Foundation
@testable import Parchment
import Testing
import ParchmentKit

private typealias W = RouteBody.Waypoint
private let a = W(lat: 0, lng: 0), b = W(lat: 0, lng: 1), c = W(lat: 1, lng: 1), d = W(lat: 1, lng: 0)
private func straight(_ w: W) -> W { RouteWaypoints.withPathMode(w, RouteWaypoints.straight) }

/// Each leg as "from>to", with `~` when drawn straight.
private func legs(_ w: [W]) -> [String] {
    func key(_ p: W) -> String { ["A", "B", "C", "D"][[a, b, c, d].firstIndex { $0.lat == p.lat && $0.lng == p.lng }!] }
    return zip(w, w.dropFirst()).map { "\(key($0))>\(key($1))\($1.pathMode == RouteWaypoints.straight ? "~" : "")" }
}

struct RouteWaypointsTests {
    @Test func insertSplitsAStraightLegIntoTwo() {
        #expect(legs(RouteWaypoints.insert([a, straight(c)], at: 1, b)) == ["A>B~", "B>C~"])
    }

    @Test func insertAtTheEndsInventsNoMode() {
        #expect(legs(RouteWaypoints.insert([a, straight(b)], at: 2, c)) == ["A>B~", "B>C"])
        #expect(RouteWaypoints.insert([straight(b)], at: 0, a)[1].pathMode == nil)
    }

    @Test func removeKeepsTheModeIntoTheNextPoint() {
        #expect(legs(RouteWaypoints.remove([a, b, straight(c)], at: 1)) == ["A>C~"])
        #expect(legs(RouteWaypoints.remove([a, straight(b), c], at: 1)) == ["A>C"])
        #expect(RouteWaypoints.remove([a, straight(b), c], at: 0)[0].pathMode == nil)
    }

    @Test func removingALoopsStartKeepsItClosed() {
        let out = RouteWaypoints.remove([a, b, c, straight(a)], at: 0)
        #expect(RouteWaypoints.isClosedLoop(out))
        #expect(legs(out) == ["B>C", "C>B~"])
    }

    @Test func reverseAndOutAndBackMirrorLegs() {
        #expect(legs(RouteWaypoints.reversed([a, straight(b), c])) == ["C>B", "B>A~"])
        #expect(legs(RouteWaypoints.outAndBack([a, straight(b), c])) == ["A>B~", "B>C", "C>B", "B>A~"])
    }

    @Test func startLoopRotatesAndKeepsModes() {
        let out = RouteWaypoints.startLoop([a, straight(b), c, d, straight(a)], at: 2)
        #expect(legs(out) == ["C>D", "D>A~", "A>B~", "B>C"])
        #expect(RouteWaypoints.isClosedLoop(out))
        #expect(RouteWaypoints.startLoop([a, b, c], at: 1) == [a, b, c])
    }

    @Test func turnaroundsFindTheApexOfAnOutAndBack() {
        #expect(RouteWaypoints.turnarounds(RouteWaypoints.outAndBack([a, b, c])) == [2])
        #expect(RouteWaypoints.turnarounds([a, b, c]).isEmpty)
    }
}

struct RoutePathJoinTests {
    @Test func runsGroupConsecutiveLegsByMode() {
        let runs = RoutePathJoin.runs([a, b, straight(c), straight(d), a])
        #expect(runs == [.init(straight: false, from: 0, to: 1), .init(straight: true, from: 1, to: 3), .init(straight: false, from: 3, to: 4)])
    }

    @Test func straightPathTimesLegsAtTheModesSpeed() {
        let path = RoutePathJoin.straightPath([a, b], mode: RouteModes.walking)
        #expect(path.geometry == [[0, 0], [1, 0]])
        #expect(abs(path.stats.duration - path.stats.distance / 1.4) < 1e-9)
        #expect(path.segments.count == 1)
    }

    @Test func joinKeepsASharedVertexOnceAndFillsElevation() {
        let routed = TripPath(geometry: [[0, 0], [1, 0]], elevation: [10, 20], segments: [.null], stats: .init(distance: 100, duration: 60, elevationGain: 10))
        let drawn = RoutePathJoin.straightPath([b, c], mode: RouteModes.walking)
        let joined = RoutePathJoin.join([routed, drawn])
        #expect(joined.geometry == [[0, 0], [1, 0], [1, 1]])
        #expect(joined.elevation == [10, 20, 20])
        #expect(joined.stats.elevationGain == 10)
        #expect(joined.segments.count == 2)
    }

    @Test func fillElevationInterpolatesAndHoldsTheEnds() {
        #expect(RoutePathJoin.fillElevation([nil, 10, nil, 30, nil]) == [10, 10, 20, 30, 30])
        #expect(RoutePathJoin.fillElevation([nil, nil]) == nil)
    }
}

struct TripPathTests {
    @Test func readsLeafLegsEdgesAndCues() throws {
        let trip = try JSONValue(data: Data("""
        { "segments": [{ "mode": "walking", "totalElevationGain": 4, "details": { "multimodalSegments": [
            { "mode": "walking", "distance": 50, "duration": 40,
              "geometry": [{ "lat": 0, "lng": 0, "elevation": 1 }, { "lat": 0, "lng": 1 }],
              "edgeSegments": [{ "startDistance": 0, "endDistance": 10.04, "surface": "paved" },
                               { "startDistance": 10.04, "endDistance": 20, "surface": "paved" }],
              "instructions": [{ "type": "depart", "text": "Go", "coordinate": { "lat": 0, "lng": 0 }, "distance": 30 },
                               { "type": "arrive", "text": "Done", "coordinate": { "lat": 0, "lng": 1 }, "distance": 0 }] }] } }],
          "tripStats": { "totalDistance": 50, "totalDuration": 40 } }
        """.utf8))
        let path = TripPath(trip: trip)
        #expect(path.geometry == [[0, 0], [1, 0]])
        #expect(path.elevation == [1, 0])
        #expect(path.stats == .init(distance: 50, duration: 40, elevationGain: 4))
        let edges = path.segments[0]["edges"]?.arrayValue
        #expect(edges?.count == 1)
        #expect(edges?[0]["endDistance"]?.numberValue == 20)
        #expect(path.segments[0]["cues"]?.arrayValue?[1]["startDistance"]?.numberValue == 30)
    }
}

struct RouteLegsTests {
    @Test func splitsARetracedPathInTravelOrder() {
        let geometry: [[Double]] = [[0, 0], [1, 0], [2, 0], [1, 0], [0, 0]]
        let wps = [W(lat: 0, lng: 0), W(lat: 0, lng: 2), W(lat: 0, lng: 0)]
        #expect(RouteLegs.split(geometry, wps) == [[[0, 0], [1, 0], [2, 0]], [[2, 0], [1, 0], [0, 0]]])
    }

    @Test func nearestLegFindsTheLegUnderAPoint() {
        let legs: [[[Double]]] = [[[0, 0], [0.01, 0]], [[0.01, 0], [0.01, 0.01]]]
        let hit = RouteLegs.nearest(legs, [0.0101, 0.005])
        #expect(hit?.leg == 1)
    }
}

struct RouteImportTests {
    private func zigzag(_ n: Int) -> [[Double]] {
        (0..<n).map { i -> [Double] in
            let lat: Double = i % 2 == 1 ? 0.0005 : 0
            return [Double(i) * 0.001, lat, 100 + Double(i)]
        }
    }

    @Test func joinsAMultiPartLineAndTakesItsName() throws {
        let collection = try JSONValue(data: Data("""
        { "type": "FeatureCollection", "features": [
          { "type": "Feature", "properties": { "name": "Summit" }, "geometry": { "type": "Point", "coordinates": [5, 5] } },
          { "type": "Feature", "properties": { "name": " Loop " },
            "geometry": { "type": "MultiLineString", "coordinates": [[[0, 0], [1, 0]], [[1, 0], [2, 0]]] } }] }
        """.utf8))
        #expect(RouteImport.track(collection, fallbackName: "file") == .init(name: "Loop", positions: [[0, 0], [1, 0], [2, 0]]))
        let points = try JSONValue(data: Data(#"{ "features": [{ "geometry": { "type": "Point", "coordinates": [0, 0] } }] }"#.utf8))
        #expect(RouteImport.track(points, fallbackName: "file") == nil)
    }

    @Test func simplifyFitsTheLimitAndKeepsBothEnds() {
        let kept = RouteImport.simplify(zigzag(500), maxPoints: 40)
        #expect(kept.count <= 40 && kept.count > 2)
        #expect(kept.first == [0, 0])
        #expect(kept.last == [0.499, 0.0005])
        #expect(RouteImport.simplify(zigzag(10), maxPoints: 40).count == 10)
    }

    @Test func waypointsKeepTheTrackStraightOrLeaveItToTheRouter() {
        let track = RouteImport.Track(name: "x", positions: zigzag(5))
        let drawn = RouteImport.waypoints(track, followRoads: false)
        #expect(drawn[0].pathMode == nil && drawn.dropFirst().allSatisfy { $0.pathMode == RouteWaypoints.straight })
        #expect(RouteImport.waypoints(track, followRoads: true).allSatisfy { $0.pathMode == nil })
    }
}

struct RoutePreferencesTests {
    @Test func drivingTakesNoPreferences() {
        let prefs = RoutePreferences(avoidHills: true, preferPaved: true, bicycleType: "Road")
        #expect(prefs.routing(RouteModes.driving) == .object([:]))
        #expect(prefs.saved(RouteModes.driving) == nil)
    }

    @Test func cyclingKeepsBikePreferencesAndWalkingDropsThem() {
        let prefs = RoutePreferences(avoidHills: true, preferPaved: true, bicycleType: "Road")
        #expect(prefs.routing(RouteModes.cycling) == .object(["hills": .number(0), "surfaceQuality": .number(1), "bicycleType": .string("Road")]))
        #expect(prefs.saved(RouteModes.walking) == .object(["avoidHills": .bool(true)]))
        #expect(RoutePreferences().saved(RouteModes.walking) == nil)
    }
}
