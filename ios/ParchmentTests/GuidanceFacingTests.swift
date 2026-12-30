import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

private func close(_ a: Double?, _ b: Double, _ tolerance: Double) -> Bool { a.map { abs($0 - b) <= tolerance } ?? false }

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
