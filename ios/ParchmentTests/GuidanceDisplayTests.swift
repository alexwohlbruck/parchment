import Foundation
import Testing
#if canImport(Parchment)
@testable import Parchment
@testable import ParchmentKit
#else
@testable import GuidanceCore
#endif

/// The web's guidance-display, turn-around, facing and timeline-position tests, and the banner headline.
private typealias F = GuidanceFixtures

private func close(_ a: Double?, _ b: Double, _ tolerance: Double) -> Bool { a.map { abs($0 - b) <= tolerance } ?? false }

struct GuidanceDisplayTests {
    private let geometry = F.polyline([(90, 200)])

    /// 200 m along a sidewalk that is West 23rd Street's for 80 m and East 23rd Street's after.
    private func sidewalk(_ name: String? = nil) -> NavRoute {
        NavRoute([NavSegmentInput(
            mode: "walking", geometry: geometry,
            instructions: [F.instruction("depart", geometry[0], distance: 200, duration: 150, streetName: name), F.instruction("destination", geometry.last!)],
            edgeSegments: [
                NavEdge(startDistance: 0, endDistance: 80, roadClass: "footway", streetName: "West 23rd Street", streetNameSource: "geometry"),
                NavEdge(startDistance: 80, endDistance: 95, roadClass: "footway"),
                NavEdge(startDistance: 95, endDistance: 200, roadClass: "footway", streetName: "East 23rd Street", streetNameSource: "geometry"),
            ]
        )])
    }

    @Test func followsTheStreetBesideTheSidewalkAsItChanges() {
        let route = sidewalk("East 23rd Street")
        #expect(GuidanceDisplay.roadLabel(route, 40) == .named("West 23rd Street"))
        #expect(GuidanceDisplay.roadLabel(route, 150) == .named("East 23rd Street"))
    }

    @Test func keepsTheStepsStreetAcrossACrossingBetweenSidewalks() {
        #expect(GuidanceDisplay.roadLabel(sidewalk("East 23rd Street"), 88) == .named("East 23rd Street"))
    }

    @Test func fallsBackToTheKindOfWayWhereNothingNamesIt() {
        #expect(GuidanceDisplay.roadLabel(sidewalk(), 88) == .generic("path"))
    }

    @Test func stepRoadNamesAnUnnamedStepFromTheSidewalkUnderIt() {
        let route = sidewalk()
        #expect(GuidanceDisplay.stepRoad(route, route.steps[0], 150) == .named("East 23rd Street"))
    }

    private func label(_ edge: NavEdge) -> RoadLabel {
        var edge = edge
        edge.startDistance = 0
        edge.endDistance = 200
        let route = NavRoute([NavSegmentInput(
            mode: "walking", geometry: geometry,
            instructions: [F.instruction("depart", geometry[0], distance: 200, duration: 150), F.instruction("destination", geometry.last!)],
            edgeSegments: [edge]
        )])
        return GuidanceDisplay.roadLabel(route, 100)
    }

    @Test func namesCrosswalksRailCrossingsFootbridgesUnderpassesAndParkPaths() {
        #expect(label(NavEdge(startDistance: 0, endDistance: 0, roadClass: "footway", crossing: "MARKED")) == .generic("crosswalk"))
        #expect(label(NavEdge(startDistance: 0, endDistance: 0, roadClass: "footway", crossing: "RAILWAY_BARRIER")) == .generic("railCrossing"))
        #expect(label(NavEdge(startDistance: 0, endDistance: 0, roadClass: "footway", roadEnvironment: "bridge")) == .generic("footbridge"))
        #expect(label(NavEdge(startDistance: 0, endDistance: 0, roadClass: "path", roadEnvironment: "tunnel")) == .generic("underpass"))
        #expect(label(NavEdge(startDistance: 0, endDistance: 0, roadClass: "path", inPark: true)) == .generic("parkPath"))
    }

    @Test func fallsBackToTheClassWhereTheWayIsNothingMoreSpecific() {
        #expect(label(NavEdge(startDistance: 0, endDistance: 0, roadClass: "footway", crossing: "MISSING")) == .generic("path"))
        #expect(label(NavEdge(startDistance: 0, endDistance: 0, roadClass: "cycleway", roadEnvironment: "bridge")) == .generic("cycleway"))
        #expect(label(NavEdge(startDistance: 0, endDistance: 0, roadClass: "service", crossing: "TRAFFIC_SIGNALS")) == .generic("service"))
    }

    private func puck(_ route: NavRoute, estimated: Bool = false) -> PuckState {
        PuckState(position: route.points.last!, bearing: 90, s: 195, speed: 1, snapped: true, stepIndex: 1, estimated: estimated)
    }

    private func fix(_ route: NavRoute, position: Coordinates? = nil, accuracy: Double = 8) -> Fix {
        Fix(t: 100, position: position ?? route.points.last!, accuracy: accuracy, speed: 1, heading: nil)
    }

    @Test func arrivesOnAFreshAccurateFixAtTheDestination() {
        let route = sidewalk()
        #expect(GuidanceDisplay.hasArrived(route, puck(route), fix: fix(route), nowSec: 101))
    }

    @Test func neverArrivesOnADeadReckonedPuck() {
        let route = sidewalk()
        #expect(!GuidanceDisplay.hasArrived(route, puck(route, estimated: true), fix: fix(route), nowSec: 101))
    }

    @Test func needsTheFixItselfAtTheDestination() {
        let route = sidewalk()
        let away = Geodesy.offset(route.points.last!, meters: 120, headingDeg: 270)
        #expect(!GuidanceDisplay.hasArrived(route, puck(route), fix: fix(route, position: away), nowSec: 101))
    }

    @Test func ignoresACoarseOrStaleFix() {
        let route = sidewalk()
        #expect(!GuidanceDisplay.hasArrived(route, puck(route), fix: fix(route, accuracy: 80), nowSec: 101))
        #expect(!GuidanceDisplay.hasArrived(route, puck(route), fix: fix(route), nowSec: 160))
        #expect(!GuidanceDisplay.hasArrived(route, puck(route), fix: nil, nowSec: 101))
    }

    private let home = Coordinates(lat: 40.7, lng: -73.99)

    @Test func isHomeWithin75mOfTheSavedHome() {
        #expect(GuidanceDisplay.endsAtHome(Geodesy.offset(home, meters: 70, headingDeg: 0), home: home))
        #expect(!GuidanceDisplay.endsAtHome(Geodesy.offset(home, meters: 80, headingDeg: 0), home: home))
    }

    @Test func isNotHomeWithoutADestinationOrASavedHome() {
        #expect(!GuidanceDisplay.endsAtHome(nil, home: home))
        #expect(!GuidanceDisplay.endsAtHome(home, home: nil))
    }

    @Test func roundsBannerDistancesTheWayPeopleSayThem() {
        let say = { (m: Double, metric: Bool) in
            let d = GuidanceDisplay.bannerDistance(m, metric: metric)
            return "\(d.value) \(d.unit.rawValue)"
        }
        #expect(say(4, true) == "10 m")
        #expect(say(143, true) == "140 m")
        #expect(say(430, true) == "450 m")
        #expect(say(1234, true) == "1.2 km")
        #expect(say(12_345, true) == "12 km")
        #expect(say(10, false) == "30 ft")
        #expect(say(100, false) == "350 ft")
        #expect(say(644, false) == "0.4 mi")
        #expect(say(20_000, false) == "12 mi")
    }

    @Test func mentionsTheManeuverAfterNextOnlyWhenItFollowsClosely() {
        let route = F.gridWalk([])
        let atStart = GuidanceDisplay.summarize(route, PuckState(position: route.points[0], bearing: 0, s: 10, speed: 1.4, snapped: true,
                                                                 stepIndex: 0, estimated: false), durations: [840])
        #expect(atStart.next?.instruction.streetName == "Bedford Avenue")
        #expect(atStart.then == nil)
        #expect(close(atStart.distanceToNext, 990, 1))
        #expect(close(atStart.remainingSeconds, 840 * (route.length - 10) / route.length, 0.01))
    }

    @Test func postsLimitsInTheDriversUnits() {
        #expect(GuidanceDisplay.postedLimit(kmh: 50, metric: true) == 50)
        #expect(GuidanceDisplay.postedLimit(kmh: 56, metric: false) == 35)
    }

    @Test func headlinesTheStatusWhileThereIsNoManeuver() {
        #expect(GuidanceDisplay.bannerHeadlineKey(.arrived, offRoute: false) == "guidance.banner.arrived")
        #expect(GuidanceDisplay.bannerHeadlineKey(.away, offRoute: true) == "guidance.banner.away")
        #expect(GuidanceDisplay.bannerHeadlineKey(.rerouting, offRoute: true) == "guidance.banner.rerouting")
        #expect(GuidanceDisplay.bannerHeadlineKey(.navigating, offRoute: true) == "guidance.banner.offRoute")
        #expect(GuidanceDisplay.bannerHeadlineKey(.navigating, offRoute: false) == nil)
    }
}

struct GuidanceTurnAroundTests {
    private func pose(mode: String = "walking", speed: Double? = 1.4, heading: Double? = 180, s: Double = 0, t: Double = 0) -> TravelPose {
        TravelPose(mode: mode, speed: speed, heading: heading, routeBearing: 0, s: s, t: t)
    }

    @Test func facesAwayMeasuresAcrossNorth() {
        #expect(TurnAroundWatch.facesAway(350, 170))
        #expect(!TurnAroundWatch.facesAway(350, 20))
    }

    @Test func facesAwayNeedsMoreThanASidewaysGlance() {
        #expect(!TurnAroundWatch.facesAway(0, 100))
        #expect(TurnAroundWatch.facesAway(0, 120))
    }

    @Test func turnsRoundAppliesToWalkersAndSlowCyclistsOnly() {
        #expect(TurnAroundWatch.turnsRound(mode: "walking", speed: 2))
        #expect(TurnAroundWatch.turnsRound(mode: "cycling", speed: 2))
        #expect(TurnAroundWatch.turnsRound(mode: "biking", speed: nil))
        #expect(!TurnAroundWatch.turnsRound(mode: "cycling", speed: 6))
        #expect(!TurnAroundWatch.turnsRound(mode: "driving", speed: 0))
        #expect(!TurnAroundWatch.turnsRound(mode: "transit", speed: 0))
    }

    @Test func cardinalNamesTheNearestOfEightPoints() {
        #expect(Cardinal(bearing: 0) == .north)
        #expect(Cardinal(bearing: 359) == .north)
        #expect(Cardinal(bearing: 100) == .east)
        #expect(Cardinal(bearing: -45) == .northwest)
    }

    @Test func raisesOnceWhileTheTravellerFacesAway() {
        var watch = TurnAroundWatch()
        check(watch.update(pose()))
        check(!watch.update(pose(heading: 170)))
        #expect(watch.active)
    }

    @Test func clearsOnceTheTravellerFacesTheRouteAndStaysClear() {
        var watch = TurnAroundWatch()
        _ = watch.update(pose())
        check(!watch.update(pose(heading: 20)))
        #expect(!watch.active)
        check(!watch.update(pose()))
    }

    @Test func waitsThroughAnInBetweenHeadingOrNone() {
        var watch = TurnAroundWatch()
        check(!watch.update(pose(heading: 90)))
        check(!watch.update(pose(heading: nil)))
        check(watch.update(pose()))
    }

    @Test func neverRaisesForADriver() {
        var watch = TurnAroundWatch()
        check(!watch.update(pose(mode: "driving")))
        check(!watch.update(pose()))
    }

    @Test func givesUpOnceTheTravellerIsUnderWay() {
        var watch = TurnAroundWatch(startS: 100)
        check(!watch.update(pose(s: 140)))
        check(!watch.update(pose(s: 140)))
    }

    @Test func warnsATravellerHeadingTheWrongWayMidRouteOnceItLasts() {
        var watch = TurnAroundWatch()
        _ = watch.update(pose(heading: 0))
        check(!watch.update(pose(s: 200, t: 10)))
        check(!watch.update(pose(s: 198, t: 12)))
        check(watch.update(pose(s: 195, t: 14)))
        #expect(watch.active)
        check(!watch.update(pose(heading: 10, s: 195, t: 15)))
        #expect(!watch.active)
    }

    @Test func ignoresAMidRouteWalkerWhoStopsAndLooksAround() {
        var watch = TurnAroundWatch()
        _ = watch.update(pose(heading: 0))
        for t in 10..<30 { check(!watch.update(pose(speed: 0.2, s: 200, t: Double(t)))) }
    }

    @Test func warnsAFastCyclistButNeverADriver() {
        var cyclist = TurnAroundWatch()
        _ = cyclist.update(pose(mode: "cycling", speed: 6))
        check(cyclist.update(pose(mode: "cycling", speed: 6, t: 5)))
        var driver = TurnAroundWatch()
        _ = driver.update(pose(mode: "driving", speed: 10))
        check(!driver.update(pose(mode: "driving", speed: 10, t: 30)))
    }

    @Test func holdsTheStartHeadingForDriversAndRidingCyclists() {
        #expect(StartHeading.heading(StartMotion(heading: 90, speed: 0), mode: "driving") == 90)
        #expect(StartHeading.heading(StartMotion(heading: 90, speed: 6), mode: "cycling") == 90)
        #expect(StartHeading.heading(StartMotion(heading: 90, speed: 2), mode: "cycling") == nil)
        #expect(StartHeading.heading(StartMotion(heading: 90, speed: 2), mode: "walking") == nil)
        #expect(StartHeading.heading(nil, mode: "driving") == nil)
    }
}

struct GuidanceFacingTests {
    private let inHand = CompassReading(heading: 200, accuracy: 10, tilt: 40)

    private func weight(_ speed: Double, _ mode: String, _ compass: CompassReading? = nil) -> Double {
        FacingFilter.compassWeight(speed: speed, mode: mode, compass: compass ?? inHand)
    }

    @Test func letsTheCompassDecideForAWalkerStandingStill() {
        #expect(weight(0, "walking") == 1)
    }

    @Test func handsOverToTheRouteAtWalkingPace() {
        #expect(weight(1.4, "walking") == 0)
        let slow = weight(0.85, "cycling")
        #expect(slow > 0 && slow < 1)
    }

    @Test func neverUsesTheCompassInACar() {
        #expect(weight(0, "driving") == 0)
        #expect(weight(0, "transit") == 0)
    }

    @Test func ignoresAPocketedFaceDownOrUncalibratedPhone() {
        for reading in [CompassReading(heading: 200, accuracy: 10, tilt: 88), CompassReading(heading: 200, accuracy: 10, tilt: -80),
                        CompassReading(heading: 200, accuracy: -1, tilt: 40), CompassReading(heading: 200, accuracy: 45, tilt: 40)] {
            #expect(weight(0, "walking", reading) == 0)
        }
    }

    @Test func trustsAPhoneThatReportsNoAccuracyOrTilt() {
        #expect(weight(0, "walking", CompassReading(heading: 200, accuracy: nil, tilt: nil)) == 1)
    }

    @Test func followsAWalkersCompassAtAnyPace() {
        #expect(FacingFilter.puckCompassWeight(speed: 1.4, mode: "walking", compass: inHand) == 1)
        #expect(FacingFilter.puckCompassWeight(speed: 1.4, mode: "walking", compass: CompassReading(heading: 200, accuracy: 10, tilt: 88)) == 0)
        #expect(FacingFilter.puckCompassWeight(speed: 4, mode: "biking", compass: inHand) == 0)
    }

    @Test func keepsTheRouteUnlessTheCourseRunsAgainstIt() {
        #expect(FacingFilter.travelBearing(90, nil) == 90)
        #expect(FacingFilter.travelBearing(90, 120) == 90)
        #expect(FacingFilter.travelBearing(90, 270) == 270)
        #expect(FacingFilter.travelBearing(nil, 45) == 45)
    }

    @Test func holdBearingIgnoresWobbleAndFollowsARealTurn() {
        #expect(FacingFilter.hold(355, 3) == 355)
        #expect(FacingFilter.hold(355, 20) == 20)
        #expect(FacingFilter.hold(nil, 20) == 20)
    }

    private func run(_ filter: inout FacingFilter, _ input: FacingInput, from: Double, seconds: Double) -> Facing {
        var facing = filter.update(input, t: from)
        var t = from
        while t <= from + seconds {
            facing = filter.update(input, t: t)
            t += 1.0 / 60
        }
        return facing
    }

    private func input(course: Double? = nil, route: Double? = 90, speed: Double, mode: String = "walking", compass: CompassReading? = nil) -> FacingInput {
        FacingInput(routeBearing: route, course: course, speed: speed, mode: mode, compass: compass ?? inHand)
    }

    @Test func turnsFromTheRouteToTheCompassWhenTheWalkerStops() {
        var filter = FacingFilter()
        #expect(filter.update(input(speed: 0), t: 0).bearing == 90)
        #expect(close(run(&filter, input(speed: 0), from: 0, seconds: 3).bearing, 200, 0.5))
    }

    @Test func keepsThePuckOnAWalkersCompassAsTheCameraEasesBack() {
        var filter = FacingFilter()
        _ = run(&filter, input(speed: 0), from: 0, seconds: 3)
        let moving = run(&filter, input(speed: 1.5), from: 3, seconds: 3)
        #expect(close(moving.bearing, 200, 0.5))
        #expect(close(moving.weight, 0, 0.005))
    }

    @Test func easesARidingCyclistBackToTheRoute() {
        var filter = FacingFilter()
        _ = run(&filter, input(speed: 0, mode: "biking"), from: 0, seconds: 3)
        #expect(close(run(&filter, input(speed: 4, mode: "biking"), from: 3, seconds: 3).bearing, 90, 0.5))
    }

    @Test func pointsAPocketedPhonesPuckAlongACourseAgainstTheRoute() {
        let pocketed = CompassReading(heading: 200, accuracy: 10, tilt: 88)
        var filter = FacingFilter()
        #expect(run(&filter, input(course: 265, speed: 1.4, compass: pocketed), from: 0, seconds: 1).bearing == 265)
        #expect(run(&filter, input(course: 100, speed: 1.4, compass: pocketed), from: 1, seconds: 1).bearing == 90)
    }

    @Test func takesTheCompassOutrightWhenTheRouteGivesNoCourse() {
        var filter = FacingFilter()
        #expect(close(run(&filter, input(route: nil, speed: 0), from: 0, seconds: 0.1).bearing, 200, 0.5))
        var driving = FacingFilter()
        #expect(driving.update(input(route: nil, speed: 0, mode: "driving"), t: 0).bearing == nil)
    }
}

struct GuidanceTimelinePositionTests {
    private let anchors = [TimelineAnchor(s: 0, y: 10), TimelineAnchor(s: 100, y: 50), TimelineAnchor(s: 100, y: 120), TimelineAnchor(s: 300, y: 220)]

    @Test func hasNoHeightWithoutAnchors() {
        #expect(TimelinePosition.y([], 50) == nil)
    }

    @Test func interpolatesBetweenTheAnchorsEitherSide() {
        #expect(TimelinePosition.y(anchors, 50) == 30)
        #expect(TimelinePosition.y(anchors, 200) == 170)
    }

    @Test func jumpsAcrossAnchorsThatShareADistance() {
        #expect(close(TimelinePosition.y(anchors, 99.9), 49.96, 0.005))
        #expect(close(TimelinePosition.y(anchors, 100.1), 120.05, 0.005))
    }

    @Test func clampsToTheEnds() {
        #expect(TimelinePosition.y(anchors, -20) == 10)
        #expect(TimelinePosition.y(anchors, 900) == 220)
    }
}
