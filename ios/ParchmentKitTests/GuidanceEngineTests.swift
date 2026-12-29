import Foundation
import Testing
@testable import ParchmentKit

/// The web's guidance-engine, off-route, dead-reckoning, pedometer and gps-cadence tests.
private typealias F = GuidanceFixtures

private func close(_ a: Double, _ b: Double, _ tolerance: Double) -> Bool { abs(a - b) <= tolerance }

private func fix(_ t: Double, _ position: Coordinates, accuracy: Double = 5, speed: Double? = 10, heading: Double? = 0) -> Fix {
    Fix(t: t, position: position, accuracy: accuracy, speed: speed, heading: heading)
}

/// Fixes every second along the route at `speed`, from `from` to `to` seconds.
private func drive(_ engine: GuidanceEngine, _ route: NavRoute, from: Int = 1, to: Int, speed: Double = 10) {
    for t in from...to { engine.pushFix(fix(Double(t), route.point(at: speed * Double(t)), speed: speed)) }
}

struct GuidanceEngineTests {
    private func replay(_ seed: UInt32) -> (errors: [Double], maxStepBack: Double, route: NavRoute, engine: GuidanceEngine) {
        let route = NavRoute([F.cityDrive()])
        let track = RouteDrive.synthesize(route, fallbackMode: "driving", startTimeMs: 0, seed: seed)
        var noise = FixNoise(.realistic, seed: seed)
        let engine = GuidanceEngine(route)
        let end = Int(track[track.count - 1].timeMs / 1000)
        var errors: [Double] = []
        var lastS = -Double.infinity
        var maxStepBack = 0.0

        for fixT in 1...max(1, end) {
            let t0 = Double(fixT)
            guard let truth = SimPoint.at(track, timeMs: t0 * 1000) else { continue }
            if let noisy = noise.next(truth, dtSec: 1) {
                engine.pushFix(Fix(t: t0, position: noisy.position, accuracy: noisy.accuracy, speed: noisy.speed, heading: noisy.heading), now: t0 + 0.3)
            }
            for frame in 0..<60 {
                let t = t0 + 0.3 + Double(frame) / 60
                guard let puck = engine.sample(t) else { continue }
                maxStepBack = max(maxStepBack, lastS - puck.s)
                lastS = puck.s
                if let actual = SimPoint.at(track, timeMs: t * 1000) { errors.append(Geodesy.distanceMeters(puck.position, actual.coordinates)) }
            }
        }
        return (errors.sorted(), maxStepBack, route, engine)
    }

    @Test(arguments: [1, 7, 42] as [UInt32])
    func followsANoisyDriveCloselyAndNeverRunsBackwards(seed: UInt32) {
        let (errors, maxStepBack, _, _) = replay(seed)
        #expect(errors.count > 5000)
        #expect(errors[errors.count / 2] < 4)
        #expect(errors[Int(Double(errors.count) * 0.95)] < 12)
        #expect(maxStepBack == 0)
    }

    @Test func keepsThePuckHalfALaneRightOfADrivenCentreline() throws {
        let (_, _, route, engine) = replay(3)
        let puck = try #require(engine.sample(1e6))
        #expect(puck.snapped)
        #expect(Geodesy.distanceMeters(puck.position, RouteLine.drawnPoint(route, puck.s)) < 0.01)
        #expect(close(Geodesy.distanceMeters(puck.position, route.point(at: puck.s)), 1.8, 0.05))
    }

    @Test func leavesTheRouteAfterSustainedFixesAwayFromIt() {
        let route = NavRoute([F.cityDrive()])
        let engine = GuidanceEngine(route)
        drive(engine, route, to: 10)
        var position = route.point(at: 100)
        for t in 11...16 {
            position = Geodesy.offset(position, meters: 15, headingDeg: 270)
            engine.pushFix(fix(Double(t), position, speed: 15, heading: 270))
        }
        #expect(engine.isOffRoute)
        #expect(engine.sample(16)?.snapped == false)
    }

    @Test func snapsToANewRouteAfterARerouteKeepingItsSpeed() throws {
        let route = NavRoute([F.cityDrive()])
        let engine = GuidanceEngine(route)
        drive(engine, route, to: 10)
        var position = route.point(at: 100)
        for t in 11...16 {
            position = Geodesy.offset(position, meters: 15, headingDeg: 270)
            engine.pushFix(fix(Double(t), position, speed: 15, heading: 270))
        }
        let detour = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline([(270, 300), (0, 500)], from: position))])
        engine.setRoute(detour)
        engine.pushFix(fix(17, detour.point(at: 15), speed: 15, heading: 270))
        let puck = try #require(engine.sample(17.5))
        #expect(puck.snapped)
        #expect(puck.s > 5)
        #expect(puck.speed > 5)
    }

    @Test func picksTheVehicleUpFarAlongTheRouteOutOfATunnel() {
        let route = NavRoute([NavSegmentInput(mode: "transit", geometry: F.polyline([(0, 4000)]))])
        let engine = GuidanceEngine(route)
        drive(engine, route, to: 20)
        for t in 200...203 {
            engine.pushFix(fix(Double(t), route.point(at: 2000 + 10 * Double(t - 200)), accuracy: 8))
            #expect(!engine.isOffRoute)
        }
        #expect((engine.sample(203.5)?.s ?? 0) > 2000)
    }

    @Test func holdsThePuckWhereItIsPinnedUntilReleased() {
        let route = NavRoute([F.cityDrive()])
        let engine = GuidanceEngine(route)
        drive(engine, route, to: 10)
        engine.hold(40)
        let held = engine.sample(12)
        #expect(held?.s == 40 && held?.speed == 0 && held?.snapped == true)
        engine.hold(nil)
        #expect((engine.sample(12)?.s ?? 0) > 100)
    }
}

struct GuidanceEngineSignalTests {
    private static let walk = 1.4
    private let route = NavRoute([{ var drive = F.cityDrive(); drive.mode = "walking"; return drive }()])

    private func walkTo(_ engine: GuidanceEngine, _ until: Int, from: Int = 1) {
        for t in from...until {
            engine.pushFix(fix(Double(t), route.point(at: Self.walk * Double(t)), speed: Self.walk, heading: nil))
        }
    }

    private func steps(_ engine: GuidanceEngine, _ from: Double, _ to: Double, speed: Double, seed: UInt32 = 3) {
        var random = SeededRandom(seed: seed)
        var t = from
        while t < to {
            engine.pushMotion(MotionSample(t: t, accelWithGravity: MotionSynth.acceleration(t, speed: speed, random: &random), rotationRate: Vec3(x: 0, y: 0, z: 0)))
            t += 0.02
        }
    }

    private func scattered(_ t: Double, _ s: Double, _ random: inout SeededRandom) -> Fix {
        let accuracy = 30 + random.next() * 470
        let along = min(route.length, max(0, s + (random.next() * 2 - 0.5) * 600))
        let position = Geodesy.offset(route.point(at: along), meters: random.next() * accuracy, headingDeg: random.next() * 360)
        let speed = random.next() < 0.5 ? nil : random.next() * 4
        return Fix(t: t, position: position, accuracy: accuracy, speed: speed, heading: nil)
    }

    private func s(_ engine: GuidanceEngine, _ t: Double) -> Double { engine.sample(t)?.s ?? .nan }

    @Test func coarseScatteredFixesNeverFlingThePuck() {
        let engine = GuidanceEngine(route)
        steps(engine, 0, 120, speed: Self.walk)
        walkTo(engine, 60)
        var random = SeededRandom(seed: 11)
        var furthest = 0.0
        for t in 61...120 {
            engine.pushFix(scattered(Double(t), Self.walk * Double(t), &random))
            for f in 0..<4 {
                let at = Double(t) + Double(f) / 4
                furthest = max(furthest, s(engine, at) - Self.walk * at)
            }
        }
        #expect(furthest < 40)
        #expect(abs(s(engine, 120) - Self.walk * 120) < 30)
    }

    @Test func aRunOfAgreeingGhostFixesFarAheadIsNotARelocation() {
        let engine = GuidanceEngine(route)
        walkTo(engine, 60)
        var furthest = 0.0
        for t in 61...70 {
            if t <= 64 {
                engine.pushFix(fix(Double(t), route.point(at: Self.walk * Double(t) + 150), accuracy: 20, speed: Self.walk, heading: nil))
            } else {
                walkTo(engine, t, from: t)
            }
            furthest = max(furthest, s(engine, Double(t) + 0.5) - Self.walk * (Double(t) + 0.5))
        }
        #expect(furthest < 15)
    }

    @Test func relocatesOnceGoodFixesKeepAgreeingOutOfReach() {
        let engine = GuidanceEngine(route)
        walkTo(engine, 30)
        for t in 31...40 {
            engine.pushFix(fix(Double(t), route.point(at: 900 + Self.walk * Double(t)), accuracy: 8, speed: Self.walk, heading: nil))
        }
        #expect(s(engine, 40) > 900)
    }

    @Test func aRelocationMovesThePuckAtOnceAndFixesCarryOn() {
        let engine = GuidanceEngine(route)
        walkTo(engine, 30)
        engine.hold(20)
        engine.relocate(600, t: 31)
        #expect(!engine.holding)
        #expect(close(s(engine, 31), 600, 0.5))
        for t in 32...40 {
            engine.pushFix(fix(Double(t), route.point(at: 600 + Self.walk * Double(t - 31)), accuracy: 8, speed: Self.walk, heading: nil))
        }
        #expect(abs(s(engine, 40) - (600 + Self.walk * 9)) < 10)
    }

    @Test func marksThePuckEstimatedWhileLostWithGrowingUncertainty() {
        let drive = NavRoute([F.cityDrive()])
        let engine = GuidanceEngine(drive)
        for t in 1...10 { engine.pushFix(fix(Double(t), drive.point(at: 10 * Double(t)))) }
        #expect(engine.sample(11)?.estimated == false)
        #expect(engine.sample(20)?.estimated == true)
        let early = engine.diagnostics.sigma
        _ = engine.sample(40)
        #expect(engine.diagnostics.sigma > early)
        engine.pushFix(fix(41, drive.point(at: 380)))
        #expect(engine.sample(41)?.estimated == false)
    }

    @Test func stepsHoldThePuckToTheWalkWhileCanyonFixesDriftAhead() {
        let engine = GuidanceEngine(route)
        steps(engine, 0, 100, speed: Self.walk)
        walkTo(engine, 60)
        for t in 61...100 {
            let drift = 3 * Double(t - 60)
            engine.pushFix(fix(Double(t), route.point(at: Self.walk * Double(t) + drift), accuracy: 30 + Double(t % 4) * 5, speed: Self.walk + 3, heading: nil))
        }
        #expect(s(engine, 100) - Self.walk * 100 < 40)
    }

    @Test func waitsForAFixAtTheNextStopOfADeadReckonedWalk() {
        let engine = GuidanceEngine(route)
        steps(engine, 0, 600, speed: Self.walk)
        walkTo(engine, 400)
        #expect(s(engine, 600) <= 600 + 15)
    }

    @Test func afterAGapAFixBeyondWalkingReachDoesNotMoveThePuck() {
        let engine = GuidanceEngine(route)
        walkTo(engine, 60)
        engine.pushFix(fix(120, route.point(at: 1450), accuracy: 40, speed: 1, heading: nil))
        engine.pushFix(fix(121, route.point(at: 1452), accuracy: 40, speed: 1, heading: nil))
        #expect(s(engine, 121) < Self.walk * 121 + 2.5 * 60)
    }

    @Test func stepsCarryThePuckThroughALongGap() {
        let engine = GuidanceEngine(route)
        steps(engine, 0, 150, speed: Self.walk)
        walkTo(engine, 60)
        #expect(abs(s(engine, 150) - Self.walk * 150) < 15)
    }

    @Test func standingStillHoldsThePuckWithoutAFix() {
        let engine = GuidanceEngine(route)
        steps(engine, 0, 60, speed: Self.walk)
        walkTo(engine, 60)
        steps(engine, 60, 120, speed: 0)
        #expect(s(engine, 120) - Self.walk * 60 < 8)
    }

    @Test func leavingAWalkFasterThanWalkingPaceGoesOffRouteNotToTheLaterLegItNears() throws {
        let line = F.polyline([(0, 600), (90, 250), (180, 500)])
        let walk = NavRoute([NavSegmentInput(mode: "walking", geometry: line)])
        let engine = GuidanceEngine(walk)
        for t in 1...200 {
            engine.pushFix(fix(Double(t), walk.point(at: Self.walk * Double(t)), speed: Self.walk, heading: nil))
        }
        let from = walk.point(at: Self.walk * 200)
        for t in stride(from: 202, through: 210, by: 2) {
            engine.pushFix(fix(Double(t), Geodesy.offset(from, meters: 20 * Double(t - 200), headingDeg: 90), speed: nil, heading: nil))
        }
        let puck = try #require(engine.sample(210))
        #expect(engine.isOffRoute)
        #expect(!puck.snapped)
        #expect(puck.s < 600)
    }

    @Test func coastingWithoutSensorsStopsShortOfTheNextManeuver() {
        let drive = NavRoute([F.cityDrive()])
        let engine = GuidanceEngine(drive)
        for t in 1...30 { engine.pushFix(fix(Double(t), drive.point(at: 15 * Double(t)), speed: 15)) }
        for t in stride(from: 30, through: 150, by: 5) { #expect(s(engine, Double(t)) <= 600 + 15) }
    }

    @Test(arguments: [10.0, 0.0])
    func goodFixesFarDownTheLineMoveThePuckAfterARideGap(speed: Double) {
        let walk = F.polyline([(0, 300)])
        let ride = NavRoute([
            NavSegmentInput(mode: "walking", geometry: walk),
            NavSegmentInput(mode: "transit", geometry: F.polyline([(90, 6000)], from: walk.last!)),
        ])
        let engine = GuidanceEngine(ride)
        for t in 0..<60 { engine.pushFix(fix(Double(t), ride.point(at: 300), accuracy: 8, speed: 0, heading: nil)) }
        for t in 60..<300 { _ = engine.sample(Double(t)) }
        for t in 300..<310 { engine.pushFix(fix(Double(t), ride.point(at: 2000), accuracy: 10, speed: speed, heading: nil)) }
        #expect(!engine.isOffRoute)
        #expect((engine.sample(310)?.s ?? 0) > 1950)
    }
}

struct GuidanceOffRouteTests {
    private let onRoute = OffRouteInput(offset: 0, accuracy: 5, speed: 1.4, courseError: 0, s: 200, distanceToManeuver: 100)

    private func fixesToLeave(_ mode: String, limit: Int = 30, _ change: (inout OffRouteInput) -> Void) -> Int? {
        var detector = OffRouteDetector(options: .of(mode))
        var input = onRoute
        change(&input)
        for i in 1...limit where detector.update(input) { return i }
        return nil
    }

    @Test func keepsDrivingOnTheDefaultsAndFallsBackToThem() {
        #expect(OffRouteOptions.of("driving") == OffRouteOptions())
        #expect(OffRouteOptions.of("hovercraft") == OffRouteOptions())
        #expect(OffRouteOptions.of("biking") == OffRouteOptions.of("cycling"))
    }

    @Test func walkingLeavesAt25mSustainedWithGoodGPS() {
        #expect(fixesToLeave("walking") { $0.offset = 25 } == 3)
        #expect(fixesToLeave("walking") { $0.offset = 18 } == nil)
    }

    @Test func cyclingSitsBetweenWalkingAndDriving() {
        #expect(fixesToLeave("cycling") { $0.offset = 25 } == nil)
        #expect(fixesToLeave("cycling") { $0.offset = 35 } == 2)
    }

    @Test func drivingStillNeeds50m() {
        #expect(fixesToLeave("driving") { $0.offset = 45; $0.speed = 10 } == nil)
        #expect(fixesToLeave("driving") { $0.offset = 55; $0.speed = 10 } == 2)
    }

    @Test func walkingIgnoresASingleFarFixWithPoorAccuracy() {
        var detector = OffRouteDetector(options: .walking)
        for _ in 0..<5 { detector.update(onRoute) }
        var far = onRoute
        far.offset = 45
        far.accuracy = 30
        check(!detector.update(far))
        for _ in 0..<5 { check(!detector.update(onRoute)) }
    }

    @Test func theDepartureGraceForgivesAStartBesideTheRouteNotFarFromIt() {
        #expect(fixesToLeave("driving") { $0.s = 0; $0.offset = 120 } == nil)
        #expect(fixesToLeave("driving") { $0.s = 0; $0.offset = 2000 } == 2)
    }

    @Test func theDepartureGraceEndsOnceTheTravellerHeadsAwayFromTheStart() {
        var detector = OffRouteDetector(options: .driving)
        func at(_ offset: Double) -> Bool {
            detector.update(OffRouteInput(offset: offset, accuracy: 5, speed: 11, courseError: 100, s: 0, distanceToManeuver: 100))
        }
        #expect([60, 55, 70, 60].map(at) == [false, false, false, false])
        #expect([85, 100].map(at) == [false, true])
    }

    @Test func walkingBackAlongTheRouteCountsASidewaysCourseDoesNot() {
        #expect(fixesToLeave("walking") { $0.courseError = 170 } == 6)
        #expect(fixesToLeave("walking") { $0.courseError = 90 } == nil)
    }

    private func secondsToLeave(_ mode: String) -> Int? {
        let route = NavRoute([NavSegmentInput(mode: mode, geometry: F.polyline([(0, 600)]))])
        let engine = GuidanceEngine(route)
        for t in 1...60 { engine.pushFix(fix(Double(t), route.point(at: 1.4 * Double(t)), accuracy: 8, speed: 1.4, heading: 0)) }
        var position = route.point(at: 1.4 * 60)
        for t in 1...40 {
            position = Geodesy.offset(position, meters: 1.4, headingDeg: 90)
            engine.pushFix(fix(Double(60 + t), position, accuracy: 8, speed: 1.4, heading: 90))
            if engine.isOffRoute { return t }
        }
        return nil
    }

    @Test func aWalkerTurningOffIsNoticedAbout24mAway() {
        let seconds = secondsToLeave("walking") ?? 0
        #expect(seconds >= 15 && seconds <= 18)
    }

    @Test func theSameWalkOnADrivingRouteTakes50mToLeave() {
        #expect((secondsToLeave("driving") ?? .max) >= 36)
    }

    @Test func aDriverWhoKeepsGoingAfterAWrongTurnLeavesTheNewRouteWithinAbout50m() {
        let route = NavRoute([F.cityDrive()])
        let engine = GuidanceEngine(route)
        var t = 0.0
        for s in stride(from: 0.0, through: 300, by: 11) {
            t += 1
            engine.pushFix(fix(t, route.point(at: s), speed: 11, heading: 0))
        }
        var position = route.point(at: 300)
        func metresToLeave() -> Double? {
            for metres in stride(from: 11.0, through: 300, by: 11) {
                position = Geodesy.offset(position, meters: 11, headingDeg: 270)
                t += 1
                engine.pushFix(fix(t, position, speed: 11, heading: 270))
                if engine.isOffRoute { return metres }
            }
            return nil
        }
        #expect((metresToLeave() ?? .infinity) <= 55)
        engine.setRoute(NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline([(180, 300), (90, 500)], from: position))]))
        #expect((metresToLeave() ?? .infinity) <= 55)
    }
}

struct GuidanceDeadReckoningTests {
    @Test func boundsAWalkerFarBelowADriverAndADriverByTheRoad() {
        let walk = NavRoute([NavSegmentInput(mode: "walking", geometry: F.polyline([(0, 300)]))])
        #expect(DeadReckoning.plausibleSpeed(walk, 100) == 2.5)
        #expect(close(DeadReckoning.plausibleSpeed(NavRoute([F.cityDrive()]), 100), 50 / 3.6 * 1.5, 1e-5))
    }

    @Test func carriesOnAtTheNextSegmentsPaceOnceAWalkEndsAtAStation() {
        let route = NavRoute([
            NavSegmentInput(mode: "walking", geometry: F.polyline([(0, 100)])),
            NavSegmentInput(mode: "transit", geometry: F.polyline([(0, 5000)], from: F.polyline([(0, 100)]).last!)),
        ])
        #expect(close(DeadReckoning.reachAhead(route, 0, seconds: 20), 50, 1e-5))
        #expect(close(DeadReckoning.reachAhead(route, 0, seconds: 60), 100 + 20 * 40, 0.5))
    }

    @Test func letsAnEstimateRunOnlyJustPastTheNextManeuver() {
        let route = NavRoute([F.cityDrive()])
        #expect(close(DeadReckoning.maneuverLimit(route, 100), 600 + DeadReckoning.maneuverOverrun, 0.5))
        #expect(close(DeadReckoning.maneuverLimit(route, 700), 1000 + DeadReckoning.maneuverOverrun, 0.5))
    }

    private let base = DeadReckoning.CoastInput(mode: "walking", speed: 1.4, lostFor: 30, stepSpeed: nil, still: nil)

    @Test func standsStillWhenTheSensorsSaySoAndWalksAtTheStepPace() {
        var still = base, stepping = base
        still.still = true
        stepping.stepSpeed = 1.2
        #expect(DeadReckoning.coastSpeed(still).speed == 0)
        #expect(DeadReckoning.coastSpeed(stepping).speed == 1.2)
    }

    @Test func settlesAFastVehicleTowardAModestSpeed() {
        let at = { (speed: Double, lostFor: Double) in
            DeadReckoning.coastSpeed(.init(mode: "driving", speed: speed, lostFor: lostFor, stepSpeed: nil, still: nil)).speed
        }
        #expect(at(25, 2) > 20)
        #expect(at(25, 120) < 9)
        #expect(at(3, 30) == 3)
    }
}

struct GuidancePedometerTests {
    private func feed(_ pedometer: inout Pedometer, _ from: Double, _ to: Double, speed: Double, hz: Double = 50) {
        var random = SeededRandom(seed: 5)
        var t = from
        while t < to {
            pedometer.push(MotionSample(t: t, accelWithGravity: MotionSynth.acceleration(t, speed: speed, random: &random), rotationRate: Vec3(x: 0, y: 0, z: 0)))
            t += 1 / hz
        }
    }

    @Test func countsASteadyWalkStepForStep() {
        var pedometer = Pedometer()
        feed(&pedometer, 0, 30, speed: 1.4)
        #expect(abs(pedometer.stepsBetween(0, 30) - 60) <= 2)
        #expect(close(pedometer.cadence(30) ?? 0, 2, 0.05))
        #expect(close(pedometer.speed(30) ?? 0, 2 * Pedometer.defaultStride, 0.05))
    }

    @Test func countsAtACoarserSamplingRate() {
        var pedometer = Pedometer()
        feed(&pedometer, 0, 30, speed: 1.4, hz: 20)
        #expect(abs(pedometer.stepsBetween(0, 30) - 60) <= 3)
    }

    @Test func sensesNoWalkStandingStillOrShakenInAVehicle() {
        var standing = Pedometer()
        feed(&standing, 0, 20, speed: 0)
        #expect(standing.stepsBetween(0, 20) == 0)
        var riding = Pedometer()
        feed(&riding, 0, 20, speed: 12)
        #expect(riding.cadence(20) == nil)
    }

    @Test func stopsReportingAWalkSoonAfterTheStepsStop() {
        var pedometer = Pedometer()
        feed(&pedometer, 0, 10, speed: 1.4)
        feed(&pedometer, 10, 14, speed: 0)
        #expect(pedometer.speed(14) == nil)
    }

    @Test func learnsTheStrideIgnoringAbsurdOnes() {
        var pedometer = Pedometer()
        pedometer.learnStride(distance: 80, steps: 100)
        #expect(pedometer.stride > Pedometer.defaultStride)
        let learned = pedometer.stride
        pedometer.learnStride(distance: 300, steps: 100)
        pedometer.learnStride(distance: 5, steps: 4)
        #expect(pedometer.stride == learned)
    }
}

struct GuidanceGpsCadenceTests {
    private func highway(t: Double = 0, tracking: Bool = true, mode: String = "driving", speed: Double = 28,
                         distanceToManeuver: Double? = 8000, ride: GpsCadence.Ride? = nil) -> GpsCadence.Input {
        GpsCadence.Input(t: t, tracking: tracking, mode: mode, speed: speed, distanceToManeuver: distanceToManeuver, ride: ride)
    }

    private func cruise(_ cadence: inout GpsCadence, from: Double = 0, mode: String = "driving", speed: Double = 28, distanceToManeuver: Double? = 8000) -> Int {
        cadence.update(highway(t: from, mode: mode, speed: speed, distanceToManeuver: distanceToManeuver))
        return cadence.update(highway(t: from + GpsCadence.cruiseSettleSec, mode: mode, speed: speed, distanceToManeuver: distanceToManeuver))
    }

    @Test func relaxesOnceAHighwayCruiseHasSettled() {
        var cadence = GpsCadence()
        #expect(cadence.update(highway(t: 0)) == GpsCadence.preciseIntervalMs)
        #expect(cadence.update(highway(t: GpsCadence.cruiseSettleSec - 1)) == GpsCadence.preciseIntervalMs)
        #expect(cadence.update(highway(t: GpsCadence.cruiseSettleSec)) == GpsCadence.cruiseIntervalMs)
    }

    @Test func staysPreciseOnCityStreetsAndOnFoot() {
        var city = GpsCadence(), foot = GpsCadence(), bike = GpsCadence()
        #expect(cruise(&city, speed: 12) == GpsCadence.preciseIntervalMs)
        #expect(cruise(&foot, mode: "walking", speed: 1.4) == GpsCadence.preciseIntervalMs)
        #expect(cruise(&bike, mode: "cycling", speed: 20) == GpsCadence.preciseIntervalMs)
    }

    @Test func tightensAheadOfTheNextManeuver() {
        var cadence = GpsCadence()
        #expect(cruise(&cadence) == GpsCadence.cruiseIntervalMs)
        #expect(cadence.update(highway(t: 30, distanceToManeuver: GpsCadence.tightenMeters - 1)) == GpsCadence.preciseIntervalMs)
    }

    @Test func tightensEarlierTheFasterTheCruise() {
        var cadence = GpsCadence()
        _ = cruise(&cadence, speed: 40)
        #expect(cadence.update(highway(t: 30, speed: 40, distanceToManeuver: 1700)) == GpsCadence.preciseIntervalMs)
    }

    @Test func needsAMarginPastTheTighteningPointToRelaxAgain() {
        var cadence = GpsCadence()
        #expect(cruise(&cadence, distanceToManeuver: GpsCadence.tightenMeters + 100) == GpsCadence.preciseIntervalMs)
        var relaxed = GpsCadence()
        #expect(cruise(&relaxed, distanceToManeuver: 5000) == GpsCadence.cruiseIntervalMs)
        #expect(relaxed.update(highway(t: 25, distanceToManeuver: GpsCadence.tightenMeters + 100)) == GpsCadence.cruiseIntervalMs)
    }

    @Test func relaxesOnTheLastStretchWithNoManeuverLeft() {
        var cadence = GpsCadence()
        #expect(cruise(&cadence, distanceToManeuver: nil) == GpsCadence.cruiseIntervalMs)
    }

    @Test func tightensAtOnceOffTheRouteAndSettlesAgainAfter() {
        var cadence = GpsCadence()
        _ = cruise(&cadence)
        #expect(cadence.update(highway(t: 30, tracking: false)) == GpsCadence.preciseIntervalMs)
        #expect(cadence.update(highway(t: 31)) == GpsCadence.preciseIntervalMs)
        #expect(cadence.update(highway(t: 31 + GpsCadence.cruiseSettleSec)) == GpsCadence.cruiseIntervalMs)
    }

    @Test func slowingBelowACruiseRestartsTheSettleTime() {
        var cadence = GpsCadence()
        _ = cruise(&cadence)
        #expect(cadence.update(highway(t: 25, speed: 8)) == GpsCadence.preciseIntervalMs)
        #expect(cadence.update(highway(t: 26)) == GpsCadence.preciseIntervalMs)
    }

    @Test func ridesSparseBetweenStopsAndTightensForTheAlightingStop() {
        var cadence = GpsCadence()
        let riding = { (cadence: inout GpsCadence, stopsLeft: Int, remaining: Double) in
            cadence.update(highway(mode: "transit", speed: 10, ride: .init(stopsLeft: stopsLeft, remaining: remaining)))
        }
        #expect(riding(&cadence, 5, 4000) == GpsCadence.rideIntervalMs)
        #expect(riding(&cadence, 3, GpsCadence.alightTightenMeters - 1) == GpsCadence.preciseIntervalMs)
        #expect(riding(&cadence, 1, 3000) == GpsCadence.preciseIntervalMs)
    }

    @Test func resetReturnsToPrecise() {
        var cadence = GpsCadence()
        _ = cruise(&cadence)
        cadence.reset()
        #expect(cadence.intervalMs == GpsCadence.preciseIntervalMs)
        #expect(cadence.update(highway(t: 100)) == GpsCadence.preciseIntervalMs)
    }
}

struct DrivingSignalLossTests {
    private let route = NavRoute([F.cityDrive()])

    private func vibration(_ engine: GuidanceEngine, endingAt t: Double, singleJolt: Bool = false) {
        for i in 0...65 {
            let jitter = singleJolt ? (i == 60 ? 4.0 : 0.0) : (i.isMultiple(of: 2) ? 0.4 : -0.4)
            engine.pushMotion(MotionSample(t: t + Double(i - 65) / 50,
                                           accelWithGravity: Vec3(x: 0, y: 0, z: 9.81 + jitter),
                                           rotationRate: Vec3(x: 0, y: 0, z: 0)))
        }
    }

    @Test func repeatedMovingFixesDoNotBecomeNewAnchors() throws {
        let engine = GuidanceEngine(route)
        drive(engine, route, to: 10)
        vibration(engine, endingAt: 11)
        for t in 11...20 { engine.pushFix(fix(Double(t), route.point(at: 100))) }
        let puck = try #require(engine.sample(20))
        #expect(puck.estimated && puck.s > 140)
        #expect(engine.diagnostics.lastFix?.t == 10)
        #expect(!engine.isOffRoute)
        // The driver actually stopped partway through that estimate.
        engine.pushFix(fix(21, route.point(at: 115), speed: 0))
        let stopped = try #require(engine.sample(21))
        #expect(!stopped.estimated && abs(stopped.s - 115) < 2)
        #expect(!engine.isOffRoute)
    }

    @Test func aReportedStopSingleJoltOrOldMotionDoesNotTriggerCoasting() {
        let engine = GuidanceEngine(route)
        drive(engine, route, to: 10)
        vibration(engine, endingAt: 11, singleJolt: true)
        #expect(!engine.consumeFrozenDrivingFix(fix(11, route.point(at: 100)), now: 11))
        vibration(engine, endingAt: 13)
        #expect(!engine.consumeFrozenDrivingFix(fix(13, route.point(at: 100), speed: 0), now: 13))
        #expect(!engine.consumeFrozenDrivingFix(fix(16, route.point(at: 100)), now: 16))
    }

    @Test func noEstimatePassesTheNextTurnOrCarriesOnIndefinitely() throws {
        let engine = GuidanceEngine(route)
        drive(engine, route, to: 55)
        let atTurn = try #require(engine.sample(70))
        #expect(atTurn.estimated && atTurn.s < 600)
        let other = GuidanceEngine(route)
        drive(other, route, to: 5)
        let bounded = try #require(other.sample(40))
        #expect(bounded.estimated && bounded.speed == 0)
        #expect(abs((other.sample(300)?.s ?? -1) - bounded.s) < 0.01)
    }

    @Test func aVehicleStopStaysStoppedWhenItsReadingExpires() throws {
        let engine = GuidanceEngine(route)
        drive(engine, route, to: 10)
        engine.pushCarSpeed(t: 16, speed: 0)
        let stopped = try #require(engine.sample(16))
        #expect(stopped.estimated && stopped.speed == 0)
        #expect(abs((engine.sample(25)?.s ?? -1) - stopped.s) < 0.01)
    }
}

struct DrivingMotionTests {
    private func feed(_ motion: inout DrivingMotion, _ i: Int, acceleration: Double, rotation: Double = 0) {
        let sample = MotionSample(t: Double(i) / 50, accelWithGravity: Vec3(x: 0, y: 0, z: 9.81),
                                  rotationRate: Vec3(x: 0, y: 0, z: rotation))
        motion.push(sample, linear: Vec3(x: acceleration, y: 0, z: 0))
    }

    private func calibrated() -> DrivingMotion {
        var motion = DrivingMotion()
        feed(&motion, 0, acceleration: 0)
        motion.accept(fix(0, F.origin, speed: 4))
        for i in 1...50 { feed(&motion, i, acceleration: -2) }
        motion.accept(fix(1, Geodesy.offset(F.origin, meters: 5, headingDeg: 0), speed: 6))
        return motion
    }

    @Test func learnsTheMountDirectionAndRecognizesBraking() {
        var motion = calibrated()
        for i in 51...100 { feed(&motion, i, acceleration: 3) }
        #expect(abs((motion.speed(at: 2) ?? -1) - 3) < 0.01)
        for i in 101...150 { feed(&motion, i, acceleration: 3) }
        for i in 151...205 { feed(&motion, i, acceleration: 0) }
        #expect(motion.speed(at: 4.1) == 0)
        #expect(motion.speed(at: 20) == 0)
    }

    @Test func refusesStaleOrRotatedSensorData() {
        var motion = calibrated()
        #expect(motion.speed(at: 5) == nil)
        feed(&motion, 51, acceleration: 3, rotation: 60)
        #expect(motion.speed(at: 1.02) == nil)
    }
}
