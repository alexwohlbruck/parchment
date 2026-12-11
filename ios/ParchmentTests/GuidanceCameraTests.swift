import Foundation
import Testing
#if canImport(Parchment)
@testable import Parchment
@testable import ParchmentKit
#else
@testable import GuidanceCore
#endif

/// The web's camera-framing, camera-gesture, framing-speed, frame-pacing and power-budget tests, and the route
/// preview camera.
private typealias F = GuidanceFixtures

private func puckAt(_ route: NavRoute, _ s: Double, _ speed: Double) -> PuckState {
    PuckState(position: route.point(at: s), bearing: route.smoothedBearing(at: s, window: 5), s: s, speed: speed, snapped: true,
              stepIndex: route.stepIndex(at: s), estimated: false)
}

private func frame(_ route: NavRoute, _ s: Double, _ speed: Double, mode: CameraMode = .follow3d, bearingMode: BearingMode = .straight,
                   travelMode: String = "driving", facing: FacingPull? = nil) -> CameraTarget {
    CameraFraming.frame(FramingInput(route: route, puck: puckAt(route, s, speed), mode: mode, bearingMode: bearingMode,
                                     travelMode: travelMode, visibleHeight: 600, facing: facing))
}

private func close(_ a: Double, _ b: Double, _ tolerance: Double = 0.005) -> Bool { abs(a - b) < tolerance }

struct CameraFramingTests {
    private let straight = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline([(0, 5000)]))])
    private let city = NavRoute([F.cityDrive()])

    @Test func showsMoreRoadAtHighwaySpeedThanInTown() {
        #expect(frame(straight, 1000, 30).zoom < frame(straight, 1000, 10).zoom - 0.5)
    }

    @Test func aStopAtALightDoesNotZoomAllTheWayIn() {
        #expect(abs(frame(city, 300, 0).zoom - frame(city, 300, 10).zoom) < 0.5)
    }

    @Test func zoomsInAndFlattensSmoothlyApproachingATurn() {
        let far = frame(city, 300, 12), near = frame(city, 560, 12), nearer = frame(city, 590, 12)
        #expect(near.zoom > far.zoom)
        #expect(nearer.zoom >= near.zoom)
        #expect(near.pitch < far.pitch)
        #expect(nearer.pitch < near.pitch)
    }

    @Test func framingEasesInWithoutAJumpAtTheEdgeOfTheManeuverZone() {
        let samples = (0..<60).map { frame(city, 300 + Double($0) * 5, 12).zoom }
        let jumps = zip(samples, samples.dropFirst()).map { abs($1 - $0) }
        #expect(jumps.max()! < 0.15)
    }

    @Test func northUpKeepsTheMapNorthAndCentresThePuck() {
        let north = frame(city, 800, 12, mode: .northUp)
        #expect(north.bearing == 0)
        #expect(north.pitch == 0)
        #expect(north.focal == 0.5)
    }

    @Test func lookAheadTurnsTowardTheUpcomingBendWithinItsClamp() {
        let lookAhead = frame(city, 570, 12, bearingMode: .lookAhead)
        let straightOn = frame(city, 570, 12, bearingMode: .straight)
        #expect(Bearing.delta(straightOn.bearing, lookAhead.bearing) > 10)
        #expect(abs(Bearing.delta(straightOn.bearing, lookAhead.bearing)) <= 45)
    }

    @Test func aStandingWalkerSeesTheMapTurnedTheWayTheyFaceExceptNorthUp() {
        let course = frame(straight, 1000, 0, travelMode: "walking").bearing
        let facing = FacingPull(bearing: Bearing.normalize(course + 120), weight: 1)
        #expect(close(frame(straight, 1000, 0, travelMode: "walking", facing: facing).bearing, facing.bearing))
        let half = FacingPull(bearing: facing.bearing, weight: 0.5)
        #expect(close(Bearing.delta(course, frame(straight, 1000, 0, travelMode: "walking", facing: half).bearing), 60))
        #expect(frame(straight, 1000, 0, mode: .northUp, facing: facing).bearing == 0)
    }

    @Test func walkingFramesTighterThanDriving() {
        #expect(frame(straight, 1000, 1.4, travelMode: "walking").zoom > frame(straight, 1000, 1.4).zoom)
    }

    @Test func puckSitsLowOnATallPhoneMap() {
        #expect(CameraFraming.puckFocal(.follow3d, visibleHeight: 700) == CameraTuning.standard.focal)
    }

    @Test func puckRisesOnAShortMapSoTheRoadNameStillFitsBelow() {
        let focal = CameraFraming.puckFocal(.headingUp, visibleHeight: 300)
        #expect(close(300 * (1 - focal), CameraFraming.puckFootroom))
    }

    @Test func puckIsCentredNorthUp() {
        #expect(CameraFraming.puckFocal(.northUp, visibleHeight: 700) == 0.5)
    }

    @Test func theTopInsetPutsTheMapCentreOnTheFocalLine() {
        let top = 100.0, height = 500.0, focal = 0.8
        let inset = CameraFraming.topInset(focal: focal, visibleTop: top, visibleHeight: height)
        #expect(close((inset + top + height) / 2, top + focal * height))
        #expect(CameraFraming.topInset(focal: 0.5, visibleTop: top, visibleHeight: height) == top)
    }
}

struct FollowCameraTests {
    private let city = NavRoute([F.cityDrive()])

    @Test func settlesOnTheFramingTargetAndCentresThePuck() {
        var camera = FollowCamera(zoom: 12, pitch: 0, bearing: 180)
        let puck = puckAt(city, 300, 12)
        var last: CameraFrame?
        for i in 0...300 {
            last = camera.frame(route: city, puck: puck, mode: .follow3d, bearingMode: .straight, visible: VisibleMap(top: 0, height: 600),
                                facing: nil, budget: .of(.off), t: Double(i) / 30)
        }
        let target = frame(city, 300, 12)
        #expect(last?.center == puck.position)
        #expect(close(last!.pitch, target.pitch, 0.1))
        #expect(close(Bearing.delta(last!.bearing, target.bearing), 0, 0.1))
        #expect(last!.nextFrameSec >= FramePacing.minPanFrameSec)
    }

    @Test func neverDrawsFasterThanThePowerBudgetAllows() {
        var camera = FollowCamera(zoom: 12, pitch: 0, bearing: 180)
        let next = camera.frame(route: city, puck: puckAt(city, 300, 12), mode: .headingUp, bearingMode: .straight,
                                visible: VisibleMap(top: 0, height: 600), facing: nil, budget: .of(.extreme), t: 0)
        #expect(next.nextFrameSec >= NavPowerBudget.of(.extreme).minFrameSec)
    }

    @Test func easesTheCentreOntoADeckAndBackDown() {
        var camera = FollowCamera(zoom: 16, pitch: 45, bearing: 0)
        let puck = puckAt(city, 300, 12)
        let at = { (t: Double, lift: Double) in
            camera.frame(route: city, puck: puck, mode: .follow3d, bearingMode: .straight, visible: VisibleMap(top: 0, height: 600),
                         facing: nil, budget: .of(.off), lift: lift, t: t).lift
        }
        #expect(at(0, 0) == 0)
        let first = at(0.3, 8)
        #expect(first > 0 && first < 8)
        var lift = first
        for i in 4...90 { lift = at(Double(i) / 10, 8) }
        #expect(abs(lift - 8) < 0.01)
        for i in 91...150 { lift = at(Double(i) / 10, 0) }
        #expect(lift == 0)
    }
}

struct CameraGestureTests {
    @Test func aGestureWhileFollowingDropsIntoFreeBrowsing() {
        #expect(CameraGesture.stateAfterGesture(.following) == .free)
        #expect(CameraGesture.stateAfterGesture(.free) == .free)
        #expect(CameraGesture.stateAfterGesture(.overview) == .overview)
    }

    @Test func freeBrowsingResumesTenSecondsAfterTheLastGesture() {
        var gesture = CameraGesture()
        gesture.gestureBegan()
        gesture.gestureEnded(at: 100)
        check(!gesture.resumeIfDue(at: 109))
        gesture.gestureBegan()
        check(!gesture.resumeIfDue(at: 115))
        gesture.gestureEnded(at: 112)
        check(!gesture.resumeIfDue(at: 121))
        check(gesture.resumeIfDue(at: 122))
        #expect(gesture.state == .following)
        check(!gesture.resumeIfDue(at: 200))
    }

    @Test func overviewStaysUntilResumed() {
        var gesture = CameraGesture()
        gesture.showOverview()
        gesture.gestureBegan()
        gesture.gestureEnded(at: 0)
        check(!gesture.resumeIfDue(at: 60))
        #expect(gesture.state == .overview)
    }
}

struct FramingSpeedTests {
    private static let mph = 0.44704
    private static let frameSec = 1.0 / 30

    /// Runs a speed series (mph by second) through at frame rate; returns the framed speed each frame.
    private static func run(_ mphAt: (Double) -> Double, _ seconds: Double) -> [Double] {
        var state = FramingSpeed()
        var out: [Double] = []
        var t = 0.0
        while t <= seconds {
            out.append(state.step(mphAt(t) * mph, nowSec: t))
            t += frameSec
        }
        return out
    }

    private static func changes(_ series: [Double]) -> Int {
        zip(series, series.dropFirst()).filter { $0 != $1 }.count
    }

    /// Deterministic jitter in [-1, 1].
    private static func noise(_ t: Double) -> Double { sin(t * 2.3) * 0.6 + sin(t * 7.1 + 1) * 0.4 }

    @Test func wobbleOf14Plus3MphFramesOneSteadySpeed() {
        #expect(Self.changes(Self.run({ 14 + 3 * Self.noise($0) }, 120)) == 0)
    }

    @Test func slowDriftOfAFewMphOverMinutesStaysPut() {
        #expect(Self.changes(Self.run({ 14 + 3 * sin($0 / 20) }, 240)) == 0)
    }

    @Test func aSustainedChangeFrom12To30MphMovesTheFramingOnce() {
        let series = Self.run({ ($0 < 20 ? 12 : 30) + 2 * Self.noise($0) }, 60)
        #expect(Self.changes(series) == 1)
        #expect(series.last! > series.first!)
    }

    @Test func speedingUpIsFollowedSoonerThanSlowingDown() {
        let lag = { (from: Double, to: Double) -> Double in
            let series = Self.run({ $0 < 10 ? from : to }, 30)
            let index = zip(series, series.dropFirst()).enumerated().first { $0.element.0 != $0.element.1 }.map { $0.offset + 1 } ?? -1
            return Double(index) * Self.frameSec - 10
        }
        #expect(lag(12, 30) < lag(30, 12))
    }

    @Test func aBriefBurstDoesNotMoveTheFraming() {
        #expect(Self.changes(Self.run({ $0 > 10 && $0 < 11.5 ? 30 : 14 }, 30)) == 0)
    }

    @Test func holdZoomIgnoresRetargetsInsideTheDeadBand() {
        #expect(FramingSpeed.holdZoom(16, target: 16 + FramingSpeed.zoomDeadBand / 2, framingManeuver: false) == 16)
        #expect(FramingSpeed.holdZoom(16, target: 16.5, framingManeuver: false) == 16.5)
        #expect(FramingSpeed.holdZoom(nil, target: 15.9, framingManeuver: false) == 15.9)
    }

    @Test func aManeuverDrivesTheZoomContinuously() {
        #expect(FramingSpeed.holdZoom(16, target: 16.05, framingManeuver: true) == 16.05)
    }
}

struct FramePacingTests {
    private func motion(speed: Double = 0, zoom: Double = 17, bearingVelocity: Double = 0) -> CameraMotion {
        CameraMotion(speed: speed, zoom: zoom, lat: 35, pitch: 0, bearingVelocity: bearingVelocity)
    }

    @Test func drawsAboutOnceASecondAtAStandstill() {
        #expect(FramePacing.frameIntervalSec(motion(), stepPx: 1) == FramePacing.stillFrameSec)
    }

    @Test func drawsAWalkFarLessOftenThanADrive() {
        let walk = FramePacing.frameIntervalSec(motion(speed: 1.4, zoom: 18), stepPx: 1)
        let drive = FramePacing.frameIntervalSec(motion(speed: 13, zoom: 17), stepPx: 1)
        #expect(walk > drive * 2)
        #expect(walk <= FramePacing.maxMovingFrameSec)
    }

    @Test func drawsEveryFrameWhileTheCameraSwingsRound() {
        #expect(FramePacing.frameIntervalSec(motion(speed: 13, bearingVelocity: 90), stepPx: 1) == FramePacing.minFrameSec)
    }

    @Test func slidesStraightOnAtNoMoreThan30Fps() {
        #expect(FramePacing.frameIntervalSec(motion(speed: 30, zoom: 18), stepPx: 1) == FramePacing.minPanFrameSec)
    }

    @Test func spacesFramesFurtherForACoarserStep() {
        let m = motion(speed: 8, zoom: 16)
        #expect(close(FramePacing.frameIntervalSec(m, stepPx: 2), FramePacing.frameIntervalSec(m, stepPx: 1) * 2, 1e-9))
    }

    @Test func stepsTwiceAsFarOnAStraightRunBetweenTurnsAtNoMoreThan10Fps() {
        let drive = motion(speed: 13, zoom: 17)
        #expect(close(FramePacing.frameIntervalSec(drive, stepPx: 1.5, cruising: true), FramePacing.frameIntervalSec(drive, stepPx: 1.5) * 2, 1e-9))
        #expect(FramePacing.frameIntervalSec(motion(speed: 30, zoom: 18), stepPx: 1.5, cruising: true) == FramePacing.minCruiseFrameSec)
    }

    @Test func keepsFullPaceWhileTheCameraIsStillSettlingCruisingOrNot() {
        let m = motion(speed: 13, zoom: 17, bearingVelocity: 2)
        #expect(FramePacing.frameIntervalSec(m, stepPx: 1.5, cruising: true) == FramePacing.frameIntervalSec(m, stepPx: 1.5))
    }
}

struct PowerBudgetTests {
    @Test func capsTheFrameRateHarderTheDeeperTheSaver() {
        let floors = PowerSaver.allCases.map { NavPowerBudget.of($0).minFrameSec }
        #expect(floors[0] == 0)
        #expect(floors[1] > floors[0])
        #expect(floors[2] > floors[1])
    }

    @Test func forbids3DOnlyInExtremeSaver() {
        #expect(NavPowerBudget.of(.normal).allow3d)
        #expect(!NavPowerBudget.of(.extreme).allow3d)
    }

    @Test func flattensThe3DFollowCameraWhen3DIsForbidden() {
        #expect(NavPowerBudget.of(.extreme).cameraMode(.follow3d) == .headingUp)
        #expect(NavPowerBudget.of(.extreme).cameraMode(.northUp) == .northUp)
        #expect(NavPowerBudget.of(.normal).cameraMode(.follow3d) == .follow3d)
    }

    @Test func theCameraButtonSkipsModesTheBudgetFlattens() {
        #expect(NavPowerBudget.of(.off).nextCameraMode(after: .follow3d) == .headingUp)
        #expect(NavPowerBudget.of(.off).nextCameraMode(after: .northUp) == .follow3d)
        #expect(NavPowerBudget.of(.extreme).nextCameraMode(after: .northUp) == .headingUp)
    }
}

struct PreviewCameraTests {
    private let city = NavRoute([F.cityDrive()])

    @Test func overviewFramesTheWholeLeg() throws {
        let bounds = try #require(PreviewCamera.overview(city))
        #expect(bounds.south == F.origin.lat)
        #expect(bounds.north > bounds.south && bounds.east > bounds.west)
        #expect(PreviewCamera.overview(NavRoute([])) == nil)
    }

    @Test func focusSeesTheTurnOnApproachAtTheModesZoomAndTilt() {
        let turn = city.steps[1]
        let target = PreviewCamera.focus(city, turn)
        let camera = ModeProfile.of("driving").camera
        #expect(target.zoom == camera.maxZoom - 0.5)
        #expect(target.pitch == 50 * camera.pitchScale)
        #expect(abs(Bearing.delta(target.bearing, 0)) < 1)
        #expect(Geodesy.distanceMeters(target.center, city.point(at: turn.startDistance)) < 3)
    }
}
