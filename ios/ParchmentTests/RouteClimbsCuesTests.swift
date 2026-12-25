import Foundation
@testable import Parchment
import Testing
import ParchmentKit

/// A profile sampled every 10 m from piecewise-linear (distance, elevation) corners.
private func profile(_ corners: (Double, Double)...) -> [ElevationProfile.Point] {
    var out: [ElevationProfile.Point] = []
    for c in 0..<(corners.count - 1) {
        let (d0, e0) = corners[c], (d1, e1) = corners[c + 1]
        var d = d0
        while d < d1 {
            out.append(.init(distance: d, elevation: e0 + (e1 - e0) * (d - d0) / (d1 - d0)))
            d += 10
        }
    }
    let (d, e) = corners[corners.count - 1]
    out.append(.init(distance: d, elevation: e))
    return out
}

struct ClimbsTests {
    @Test func categoryUsesLengthTimesGradeFloors() {
        #expect(Climbs.category(7_999) == nil)
        #expect(Climbs.category(8_000) == .four)
        #expect(Climbs.category(20_000) == .three)
        #expect(Climbs.category(40_000) == .two)
        #expect(Climbs.category(70_000) == .one)
        #expect(Climbs.category(120_000) == .hc)
    }

    @Test func findsOneSteadyClimbBetweenFlats() throws {
        let climbs = Climbs.detect(profile((0, 100), (1000, 100), (4000, 280), (5000, 280)))
        #expect(climbs.count == 1)
        let climb = try #require(climbs.first)
        #expect(climb.length > 2800 && climb.length < 3200)
        #expect(climb.gain > 170)
        #expect(abs(climb.averageGrade - 6) < 0.5)
        #expect(climb.category == .three)
    }

    @Test func foldsASmallDipIntoTheClimb() {
        let climbs = Climbs.detect(profile((0, 0), (1000, 60), (1100, 55), (2000, 110)))
        #expect(climbs.count == 1)
        #expect(climbs.first.map { $0.gain > 100 } == true)
    }

    @Test func splitsClimbsSeparatedByARealDescent() {
        #expect(Climbs.detect(profile((0, 0), (1000, 60), (2000, 0), (3000, 60))).count == 2)
    }

    @Test func ignoresBumpsTooShortLowOrGentle() {
        #expect(Climbs.detect(profile((0, 0), (150, 12), (400, 12))).isEmpty)
        #expect(Climbs.detect(profile((0, 0), (500, 10))).isEmpty)
        #expect(Climbs.detect(profile((0, 0), (3000, 45))).isEmpty)
    }

    @Test func takesTheSteepest100mAsTheMaxGrade() throws {
        let climb = try #require(Climbs.detect(profile((0, 0), (500, 20), (700, 50), (1200, 70))).first)
        #expect(climb.maxGrade > 10)
        #expect(climb.maxGrade > climb.averageGrade)
    }
}

struct RouteCuesTests {
    private let legs: [JSONValue] = [
        ["geometry": [[0, 0], [0.01, 0]], "distance": 1000, "cues": [
            ["type": "start", "text": "Head east", "coordinate": [0, 0], "startDistance": 0],
            ["type": "destination", "text": "Arrive at waypoint", "coordinate": [0.01, 0], "startDistance": 1000],
        ]],
        ["geometry": [[0.01, 0], [0.02, 0]], "distance": 1000, "cues": [
            ["type": "start", "text": "Head east", "coordinate": [0.01, 0], "startDistance": 0],
            ["type": "turn", "modifier": "left", "text": "Turn left", "coordinate": [0.015, 0], "startDistance": 500],
            ["type": "roundabout", "text": "Take the 2nd exit", "coordinate": [0.018, 0], "startDistance": 800, "exitNumber": 2],
            ["type": "destination", "text": "Arrive", "coordinate": [0.02, 0], "startDistance": 1000],
        ]],
    ]
    private var along: [Double] { RouteTrack.cumulativeDistances([[0, 0], [0.01, 0], [0.01, 0], [0.02, 0]]) }

    @Test func dropsHandOverCuesAndPlacesTheRestOnTheLine() {
        let cues = RouteTrack.routeCues(legs, along)
        #expect(cues.map(\.type) == ["start", "turn", "roundabout", "destination"])
        #expect(abs(cues[1].startDistance - along[1] * 1.5) < 1e-3)
        #expect(cues[1].modifier == "left")
        #expect(cues[2].exitNumber == 2)
    }

    @Test func isEmptyForRoutesSavedWithoutAnalysis() {
        let bare = legs.map { leg -> JSONValue in ["geometry": leg["geometry"]!, "distance": 1000] }
        #expect(RouteTrack.routeCues(bare, along).isEmpty)
    }
}
