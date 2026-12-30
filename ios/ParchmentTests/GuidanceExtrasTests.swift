import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

/// The web's lanes, lane-glyph, speed-display, hazards and hazard-callouts tests.
private typealias F = GuidanceFixtures

private let at = Coordinates(lat: 40, lng: -74)

/// A glyph `back` metres before the stop line, `across` metres right of the centre, heading north.
private func glyph(_ name: String, _ back: Double, _ across: Double, direction: Double = 0) -> RoadGlyph {
    RoadGlyph(glyph: name, direction: direction, position: Coordinates(
        lat: at.lat - back / 111_320,
        lng: at.lng + across / (111_320 * cos(at.lat * .pi / 180))
    ))
}

private let approach = [
    glyph("road-arrow-left", 20, -4.5),
    glyph("road-arrow-through", 20, -1.5),
    glyph("road-arrow-through", 20, 1.5),
    glyph("road-arrow-through-right", 20, 4.5),
    // An earlier row of the same arrows, and the other direction's.
    glyph("road-arrow-left", 60, -4.5),
    glyph("road-arrow-right", 20, -9, direction: 180),
]

private func arrows(_ plan: LanePlan?) -> [String]? {
    plan?.lanes.map { $0.arrows.map(\.rawValue).joined(separator: "+") }
}

private func valid(_ plan: LanePlan?) -> [Bool]? {
    plan?.lanes.map(\.valid)
}

struct LanePlanTests {
    @Test func plannerLanesLandOnTheirStep() {
        let a = Coordinates(lat: 0, lng: 0), b = Coordinates(lat: 0.001, lng: 0), c = Coordinates(lat: 0.001, lng: 0.001)
        let turn: JSONValue = .object(["type": .string("turn"), "modifier": .string("right"),
                                       "coordinate": .object(["lat": .number(b.lat), "lng": .number(b.lng)])])
        let start: JSONValue = .object(["type": .string("depart"), "coordinate": .object(["lat": .number(0), "lng": .number(0)])])
        let lanes: JSONValue = .array([
            .object(["arrows": .array([.string("through")]), "valid": .bool(false), "recommended": .bool(false)]),
            .object(["arrows": .array([.string("through"), .string("right")]), "valid": .bool(true), "recommended": .bool(true)]),
        ])
        let segment = GuidanceFixtures.segment("driving", geometry: [a, b, c], raw: [
            "instructions": .array([start, turn]),
            "lanePlan": .array([.object(["instruction": .number(1), "lanes": lanes])]),
        ])
        let route = NavRoute([NavSegmentInput(segment)])
        #expect(route.steps[0].lanePlan == nil)
        #expect(route.steps[1].lanePlan == LanePlan(lanes: [Lane(arrows: [.through], valid: false, recommended: false),
                                                             Lane(arrows: [.through, .right], valid: true, recommended: true)]))
    }

    @Test func readsTheLanesLeftToRightFromTheRowNearestTheStopLine() {
        #expect(arrows(Lanes.lanePlan(approach, at: at, bearing: 0, kind: .right)) == ["left", "through", "through", "through+right"])
    }

    @Test func aRightTurnUsesTheRightmostLaneThatTurnsRight() throws {
        let plan = try #require(Lanes.lanePlan(approach, at: at, bearing: 0, kind: .right))
        #expect(plan.lanes.map(\.valid) == [false, false, false, true])
        #expect(plan.lanes.map(\.recommended) == [false, false, false, true])
    }

    @Test func straightOnRecommendsAMiddleThroughLane() throws {
        let plan = try #require(Lanes.lanePlan(approach, at: at, bearing: 0, kind: .straight))
        #expect(plan.lanes.map(\.valid) == [false, true, true, true])
        #expect(plan.lanes.firstIndex(where: \.recommended) == 2)
    }

    @Test func nothingWithoutAtLeastTwoPaintedLanes() {
        #expect(Lanes.lanePlan([glyph("road-arrow-left", 20, -1.5)], at: at, bearing: 0, kind: .left) == nil)
        #expect(Lanes.lanePlan(approach, at: at, bearing: 90, kind: .left) == nil)
    }

    // Delancey St westbound at the Bowery, bearing right onto Kenmare St: a row of arrows at each carriageway's stop
    // line, at different angles.
    private let crossroad = Lanes.lanePlan([
        ("road-arrow-right", 265, 40.720362, -73.993781),
        ("road-arrow-through", 265, 40.720332, -73.993778),
        ("road-arrow-through", 265, 40.720301, -73.993775),
        ("road-arrow-left", 265, 40.720271, -73.993772),
        ("road-arrow-left", 292, 40.720183, -73.993466),
        ("road-arrow-through", 292, 40.720211, -73.993451),
        ("road-arrow-through", 292, 40.720239, -73.993436),
        ("road-arrow-right", 292, 40.720268, -73.993421),
    ].map { RoadGlyph(glyph: $0.0, direction: $0.1, position: Coordinates(lat: $0.2, lng: $0.3)) },
    at: Coordinates(lat: 40.720302, lng: -73.993994), bearing: 265, kind: .slightRight)

    @Test func atADividedCrossroadReadsOnlyTheRowNearestTheStopLine() {
        #expect(arrows(crossroad) == ["left", "through", "through", "right"])
    }

    @Test func aBendOntoTheRoadAheadKeepsToTheThroughLanes() {
        #expect(valid(crossroad) == [false, true, true, false])
        #expect(crossroad?.lanes.firstIndex(where: \.recommended) == 2)
    }

    @Test func aSlightTurnUsesLanesPaintedForItAheadOfTheThroughLanes() {
        let lanes = [glyph("road-arrow-through", 20, -1.5), glyph("road-arrow-slight-right", 20, 1.5)]
        #expect(valid(Lanes.lanePlan(lanes, at: at, bearing: 0, kind: .slightRight)) == [false, true])
    }

    @Test func aSlightTurnTurnsOffWithTheTurningLanesWhenNothingGoesAhead() {
        let lanes = [glyph("road-arrow-left", 20, -1.5), glyph("road-arrow-right", 20, 1.5)]
        #expect(valid(Lanes.lanePlan(lanes, at: at, bearing: 0, kind: .slightRight)) == [false, true])
    }

    @Test func laneHintNamesTheLanesToUseOnlyWhenSomeDoNotWork() throws {
        let hint = { (kind: ManeuverKind) in Lanes.lanePlan(approach, at: at, bearing: 0, kind: kind).flatMap(Lanes.laneHint) }
        #expect(hint(.right) == LaneHint(side: .right, count: 1))
        #expect(hint(.left) == LaneHint(side: .left, count: 1))
        #expect(hint(.straight) == LaneHint(side: .right, count: 3))
    }
}

struct LaneGlyphTests {
    @Test func lightsOnlyTheArrowATurnUsesDrawnOverTheOthers() {
        let strokes = LaneGlyph.laneStrokes(Lane(arrows: [.left, .through], valid: true, recommended: true), .left)
        #expect(strokes.map(\.arrow) == [.through, .left])
        #expect(strokes.map(\.lit) == [false, true])
    }

    @Test func lightsTheThroughArrowOfASharedLaneForABendOntoTheRoadAhead() {
        let strokes = LaneGlyph.laneStrokes(Lane(arrows: [.through, .right], valid: true, recommended: true), .slightRight)
        #expect(strokes.filter(\.lit).map(\.arrow) == [.through])
    }

    @Test func mirrorsLeftArrowsFromTheRightHandDrawings() {
        let left = LaneGlyph.laneStrokes(Lane(arrows: [.left], valid: true, recommended: false), .left)[0]
        let right = LaneGlyph.laneStrokes(Lane(arrows: [.right], valid: true, recommended: false), .right)[0]
        #expect(left.mirrored)
        #expect(left.d == right.d)
        #expect(!right.mirrored)
    }

    @Test func leavesALaneThatDoesNotLeadOnToTheManeuverUnlit() {
        #expect(!LaneGlyph.laneStrokes(Lane(arrows: [.through, .right], valid: false, recommended: false), .left).contains { $0.lit })
    }

    @Test func lightsAValidLaneWholeWhenNoneOfItsArrowsNamesTheManeuver() {
        #expect(LaneGlyph.laneStrokes(Lane(arrows: [.through], valid: true, recommended: false), .arrive).allSatisfy { $0.lit })
    }
}

struct SpeedDisplayTests {
    private func fix(_ time: Double, _ speed: Double, _ metres: Double) -> Fix {
        Fix(t: time, position: Geodesy.offset(at, meters: metres, headingDeg: 0), accuracy: 4, speed: speed)
    }

    @Test func highwayGaugeRejectsSpikeThenFalseStopWithoutExtendingFreshness() {
        var gauge = MeasuredSpeed()
        gauge.push(fix(0, 29, 0), uncertainty: 1, now: 0)
        gauge.push(fix(1, 42.5, 29), uncertainty: 1, now: 1)
        #expect(gauge.value(at: 1) == 29)
        gauge.push(fix(3, 0, 87), uncertainty: 1, now: 3)
        #expect(gauge.value(at: 3) == 29)
        #expect(gauge.value(at: 4.1) == nil)
    }

    @Test func cruiseRejectsDisputedSpeedButAcceptsRealBrakingAndRest() {
        var gauge = MeasuredSpeed()
        gauge.push(fix(0, 29, 0), uncertainty: 1, now: 0)
        gauge.push(fix(3, 42.5, 87), uncertainty: 1, now: 3)
        #expect(gauge.value(at: 3) == 29)
        gauge.push(fix(4, 19, 111), uncertainty: 1, now: 4)
        #expect(gauge.value(at: 4) == 19)
        gauge.push(fix(5, 9, 125), uncertainty: 1, now: 5)
        gauge.push(fix(6, 0, 130), uncertainty: 1, now: 6)
        #expect(gauge.value(at: 6) == 0)
    }

    @Test func aLargeChangeAfterSignalLossNeedsConfirmation() {
        var gauge = MeasuredSpeed()
        gauge.push(fix(0, 29, 0), uncertainty: 1, now: 0)
        gauge.push(fix(10, 0, 100), uncertainty: 1, now: 10)
        #expect(gauge.value(at: 10) == nil)
        gauge.push(fix(11, 0, 100), uncertainty: 1, now: 11)
        #expect(gauge.value(at: 11) == 0)
    }

    @Test func invalidAndDelayedMeasurementsDoNotDriveTheGauge() {
        var gauge = MeasuredSpeed()
        for speed in [Double.nan, .infinity, -1, 71] {
            gauge.push(fix(5, speed, 0), uncertainty: 1, now: 5)
        }
        gauge.push(fix(5, 29, 0), uncertainty: 4, now: 5)
        gauge.push(fix(6, 29, 0), uncertainty: 1, now: 5)
        gauge.push(fix(0, 29, 0), uncertainty: 1, now: 5)
        #expect(gauge.value(at: 5) == nil)
    }

    @Test func isUnderWithoutALimitOrAtIt() {
        #expect(Speeding(current: 80, limit: nil) == .under)
        #expect(Speeding(current: 50, limit: 50) == .under)
    }

    @Test func separatesALittleOverFromWellOver() {
        #expect(Speeding(current: 54, limit: 50) == .over)
        #expect(Speeding(current: 55, limit: 50) == .over)
        #expect(Speeding(current: 56, limit: 50) == .farOver)
    }

    @Test func showsEachPartOnlyWhenChosen() {
        #expect([SpeedDisplay.both.showsLimit, SpeedDisplay.both.showsSpeedometer] == [true, true])
        #expect([SpeedDisplay.limit.showsLimit, SpeedDisplay.limit.showsSpeedometer] == [true, false])
        #expect([SpeedDisplay.speedometer.showsLimit, SpeedDisplay.speedometer.showsSpeedometer] == [false, true])
        #expect([SpeedDisplay.none.showsLimit, SpeedDisplay.none.showsSpeedometer] == [false, false])
    }

    @Test func convertsToTheTravellerUnits() {
        #expect(SpeedDisplay.displaySpeed(10, metric: true) == 36)
        #expect(SpeedDisplay.displaySpeed(10, metric: false) == 22)
    }
}

private func hazard(_ kind: String, _ startDistance: Double, _ severity: String = "high") -> RouteHazard {
    RouteHazard(kind: kind, severity: severity, startDistance: startDistance, coordinate: Coordinates(lat: 0, lng: 0))
}

private func routeWith(_ hazards: [RouteHazard]) -> NavRoute {
    var drive = F.cityDrive()
    drive.hazards = hazards
    return NavRoute([drive])
}

struct HazardsTests {
    @Test func findsTheNearestAlertableHazardWithinRange() {
        let route = routeWith([hazard("traffic_signals", 200, "low"), hazard("rail_crossing", 250)])
        #expect(Hazards.upcomingHazard(route, s: 120, speed: 12)?.hazard.kind == "rail_crossing")
        #expect(Hazards.upcomingHazard(route, s: 0, speed: 12) == nil)
    }

    @Test func aSignalledCrosswalkIsCoveredByItsLight() {
        #expect(Hazards.upcomingHazard(routeWith([hazard("crosswalk", 150, "medium")]), s: 100, speed: 12) == nil)
    }

    @Test func aCrosswalkJustPastATurnIsLeftToTheTurnPrompt() {
        let route = routeWith([hazard("crosswalk", 615)])
        #expect(Hazards.upcomingHazard(route, s: 580, speed: 12) == nil)
        #expect(Hazards.crosswalkAfter(route, route.steps[1])?.startDistance == 615)
    }

    @Test func bikeLaneChangesAreAnnouncedAheadOfARider() throws {
        let route = routeWith([hazard("bike_lane_end", 300, "medium")])
        let ahead = try #require(Hazards.upcomingHazard(route, s: 250, speed: 5))
        #expect(Phrases.text(.hazard(ahead.hazard, distance: ahead.distance), metric: false, translate: GuidanceTranslator.en)
            == "Bike lane ends ahead, merge with traffic")
    }

    @Test func theAnnouncerSpeaksAnUpcomingHazardOnce() {
        let route = routeWith([hazard("rail_crossing", 250)])
        let announcer = Announcer(route, destination: route.points.last)
        let puck = PuckState(position: route.point(at: 120), bearing: 0, s: 120, speed: 12, snapped: true, stepIndex: 0, estimated: false)
        #expect(announcer.update(puck).contains { if case .hazard(let h, _) = $0 { h.kind == "rail_crossing" } else { false } })
        #expect(!announcer.update(puck).contains { if case .hazard = $0 { true } else { false } })
    }

    @Test func hazardCountsGroupByKindMostCommonFirst() {
        let counts = Hazards.hazardCounts([hazard("crosswalk", 1), hazard("traffic_signals", 2), hazard("traffic_signals", 3)])
        #expect(counts.map(\.kind) == ["traffic_signals", "crosswalk"])
        #expect(counts.map(\.count) == [2, 1])
    }
}

private func kindsAt(_ route: NavRoute, _ s: Double, turnAt: Double? = nil) -> [String] {
    HazardCallouts.hazardCallouts(route, s: s, speed: 5, turnAt: turnAt).map { "\($0.hazard.kind)@\(Int($0.hazard.startDistance))" }
}

struct HazardCalloutsTests {
    @Test func alertableHazardsAheadNearestLabelledAndTheRestCompact() {
        let route = routeWith([hazard("steps", 50), hazard("crosswalk", 120, "medium"), hazard("ford", 150), hazard("steps", 200)])
        let callouts = HazardCallouts.hazardCallouts(route, s: 100, speed: 5, turnAt: nil)
        #expect(callouts.map(\.hazard.kind) == ["ford", "steps"])
        #expect(callouts.map(\.tone) == [.danger, .caution])
        #expect(callouts.map(\.compact) == [false, true])
    }

    @Test func lightsAndRailCrossingsAreLeftToTheSignsOnTheLine() {
        let route = routeWith([hazard("traffic_signals", 120, "low"), hazard("rail_crossing", 150), hazard("sharp_curve", 200)])
        #expect(kindsAt(route, 100) == ["sharp_curve@200"])
    }

    @Test func stopAndYieldSignsAreSignsTooAndAFloodProneRoadIsADangerBubble() {
        let route = routeWith([hazard("stop", 120), hazard("give_way", 160), hazard("flood_prone", 200)])
        let callouts = HazardCallouts.hazardCallouts(route, s: 100, speed: 5, turnAt: nil)
        #expect(callouts.map(\.hazard.kind) == ["flood_prone"])
        #expect(callouts.map(\.tone) == [.danger])
    }

    @Test func aBubbleBesideASignGivesWayToIt() {
        let route = routeWith([hazard("crosswalk", 105), hazard("rail_crossing", 120), hazard("crosswalk", 135), hazard("steps", 200)])
        #expect(kindsAt(route, 100) == ["steps@200"])
    }

    @Test func capsTheCountAndTheRangeWhichGrowsWithSpeed() {
        let route = routeWith([100, 150, 200, 250, 700].map { hazard("steep_grade", $0) })
        #expect(kindsAt(route, 0) == ["steep_grade@100", "steep_grade@150", "steep_grade@200"])
        #expect(HazardCallouts.hazardCallouts(route, s: 300, speed: 5, turnAt: nil).isEmpty)
        #expect(HazardCallouts.hazardCallouts(route, s: 300, speed: 15, turnAt: nil).map(\.hazard.startDistance) == [700])
    }

    @Test func staysClearOfTheTurnCalloutAndCrosswalksFoldedIntoATurn() {
        let route = routeWith([hazard("steps", 590), hazard("crosswalk", 615), hazard("sharp_curve", 700)])
        #expect(kindsAt(route, 500, turnAt: 600) == ["sharp_curve@700"])
    }

    @Test func hazardsBunchedTogetherShowOnce() {
        let route = routeWith([hazard("crosswalk", 100), hazard("crosswalk", 110), hazard("steps", 140)])
        #expect(kindsAt(route, 0) == ["crosswalk@100", "steps@140"])
    }

    @Test func routeCalloutsShowEveryBubbleLeftIconOnlyPastAnyRange() {
        let route = routeWith([hazard("steps", 50), hazard("ford", 150), hazard("rail_crossing", 400), hazard("steep_grade", 900)])
        let callouts = HazardCallouts.routeHazardCallouts(route, s: 100, turnAt: nil)
        #expect(callouts.map(\.hazard.kind) == ["ford", "steep_grade"])
        #expect(callouts.allSatisfy { $0.compact })
    }

    @Test func routeCalloutsKeepClearOfSignsAndTheTurnCallout() {
        let route = routeWith([hazard("crosswalk", 105), hazard("traffic_signals", 120, "low"), hazard("steps", 590), hazard("sharp_curve", 900)])
        #expect(HazardCallouts.routeHazardCallouts(route, s: 0, turnAt: 600).map(\.hazard.startDistance) == [900])
    }
}
