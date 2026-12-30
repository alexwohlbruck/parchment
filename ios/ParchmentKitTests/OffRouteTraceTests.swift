import Foundation
import Testing
@testable import ParchmentKit

/// Drives through the engine with fixes shaped like a phone's: correlated position error, noisy speed and a course that
/// wanders more the slower the car goes.
private typealias F = GuidanceFixtures

private struct Trace {
    let engine: GuidanceEngine
    var random: SeededRandom
    var t = 0.0
    var truth: Coordinates
    var east = 0.0, north = 0.0
    let sigma: Double

    init(_ route: NavRoute, seed: UInt32, sigma: Double = 4, from start: Coordinates? = nil) {
        engine = GuidanceEngine(route)
        random = SeededRandom(seed: seed)
        truth = start ?? route.points[0]
        self.sigma = sigma
    }

    /// One second of driving on `heading` at `speed`; returns the fix pushed.
    @discardableResult
    mutating func drive(heading: Double, speed: Double) -> Fix {
        t += 1
        truth = Geodesy.offset(truth, meters: speed, headingDeg: heading)
        let rho = exp(-1 / 8.0)
        east = rho * east + (1 - rho * rho).squareRoot() * sigma * random.gaussian()
        north = rho * north + (1 - rho * rho).squareRoot() * sigma * random.gaussian()
        let position = Geodesy.offset(truth, meters: (east * east + north * north).squareRoot(), headingDeg: atan2(east, north) * 180 / .pi)
        let courseNoise = speed < 5 ? 12.0 : 4.0
        let fix = Fix(t: t, position: position, accuracy: sigma * 1.3, speed: max(0, speed + 0.3 * random.gaussian()),
                      heading: speed > 1 ? Bearing.normalize(heading + courseNoise * random.gaussian()) : nil)
        engine.pushFix(fix, now: t + 0.3)
        return fix
    }

    mutating func follow(_ route: NavRoute, from s: Double, seconds: Int, speed: Double) {
        for i in 1...seconds {
            let at = min(route.length, s + speed * Double(i))
            truth = route.point(at: at - speed)
            drive(heading: route.bearing(at: at), speed: speed)
        }
    }

    var puck: PuckState? { engine.sample(t + 0.5) }
}

struct OffRouteTraceTests {
    private let route = NavRoute([F.cityDrive()])

    @Test(arguments: [1, 2, 3] as [UInt32])
    func aParkingLotDetourLetsThePuckGoAtOnceThenReroutes(seed: UInt32) throws {
        var trace = Trace(route, seed: seed)
        trace.follow(route, from: 0, seconds: 20, speed: 11)
        #expect(!trace.engine.isOffRoute)
        trace.truth = route.point(at: 220)
        // Into a lot on the right at walking-pace speeds, round its aisles.
        var letGo: Int?
        var offAt: Int?
        let legs: [(heading: Double, seconds: Int)] = [(90, 10), (0, 6), (270, 4), (0, 6)]
        var second = 0
        for leg in legs {
            for _ in 0..<leg.seconds {
                second += 1
                let fix = trace.drive(heading: leg.heading, speed: 2.5)
                let puck = try #require(trace.puck)
                if letGo == nil, Geodesy.distanceMeters(puck.position, fix.position) < 8 { letGo = second }
                if offAt == nil, trace.engine.isOffRoute { offAt = second }
            }
        }
        #expect((letGo ?? .max) <= 8)
        #expect((offAt ?? .max) <= 20)
    }

    @Test(arguments: [4, 5] as [UInt32])
    func thePuckFacesTheWayTheCarIsGoingInTheLot(seed: UInt32) throws {
        var trace = Trace(route, seed: seed)
        trace.follow(route, from: 0, seconds: 20, speed: 11)
        trace.truth = route.point(at: 220)
        for _ in 0..<10 { trace.drive(heading: 90, speed: 3) }
        let puck = try #require(trace.puck)
        #expect(abs(Bearing.delta(puck.bearing, 90)) < 30)
    }

    @Test(arguments: [6, 7, 8] as [UInt32])
    func aParallelRoadIsNoticedWithinAboutABlock(seed: UInt32) {
        let straight = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline([(0, 2000)]))])
        var trace = Trace(straight, seed: seed)
        trace.follow(straight, from: 0, seconds: 10, speed: 13)
        // A frontage road 35 m east, same direction, same speed.
        trace.truth = Geodesy.offset(straight.point(at: 130), meters: 35, headingDeg: 90)
        var offAt: Int?
        for second in 1...40 {
            trace.drive(heading: 0, speed: 13)
            if trace.engine.isOffRoute { offAt = second; break }
        }
        #expect((offAt ?? .max) <= 20)
    }

    @Test(arguments: Array(10...19) as [UInt32])
    func noiseOnTheRouteNeverReroutesOrLetsGoForLong(seed: UInt32) {
        var trace = Trace(route, seed: seed, sigma: 6)
        var loose = 0
        var frames = 0
        // Stop-and-go: cruising, a crawl through a queue, and cruising again.
        for (s, seconds, speed) in [(0.0, 40, 12.0), (480, 30, 2.0), (540, 60, 12.0)] {
            for i in 1...seconds {
                let at = min(route.length - 1, s + speed * Double(i))
                trace.truth = route.point(at: max(0, at - speed))
                trace.drive(heading: route.bearing(at: at), speed: speed)
                #expect(!trace.engine.isOffRoute)
                frames += 1
                if let puck = trace.puck, Geodesy.distanceMeters(puck.position, RouteLine.drawnPoint(route, puck.s)) > 1 { loose += 1 }
            }
        }
        #expect(Double(loose) / Double(frames) < 0.05)
    }

    @Test func rejoiningNeedsTheCourseToAgreeNotOnlyTheDistance() {
        var detector = OffRouteDetector(options: .driving)
        let away = OffRouteInput(offset: 80, accuracy: 5, speed: 10, courseError: 90, s: 500, distanceToManeuver: 300, travelled: 10)
        for _ in 0..<3 { detector.update(away) }
        #expect(detector.isOffRoute)
        var crossing = away
        crossing.offset = 5
        for _ in 0..<3 { detector.update(crossing) }
        #expect(detector.isOffRoute)
        crossing.courseError = 5
        for _ in 0..<2 { detector.update(crossing) }
        #expect(!detector.isOffRoute && !detector.isDiverging)
    }

    @Test func atTheStartInALotThePuckShowsTheCarWithoutRerouting() {
        var detector = OffRouteDetector(options: .driving)
        for course in [90.0, 90, 270, 270, 90] {
            detector.update(OffRouteInput(offset: 30, accuracy: 6, speed: 3, courseError: course, s: 0, distanceToManeuver: 300, travelled: 3))
        }
        #expect(detector.isDiverging)
        #expect(!detector.isOffRoute)
    }
}

struct OffRouteTurnTests {
    /// Drives `cityDrive` at 11 m/s, 1 fix a second, and goes `bearing` after its first turn at 600 m.
    private func secondsToLeaveAtTurn(_ bearing: Double, missed: Bool) -> Int? {
        let route = NavRoute([F.cityDrive()])
        let engine = GuidanceEngine(route)
        var t = 0.0, s = 0.0
        while s < 600 {
            t += 1
            engine.pushFix(Fix(t: t, position: route.point(at: s), accuracy: 5, speed: 11, heading: 0))
            s += 11
        }
        var position = route.point(at: 600)
        for second in 1...30 {
            if missed { position = Geodesy.project(position, speedMps: 11, headingDeg: bearing, seconds: 1) } else { s += 11 }
            t += 1
            engine.pushFix(Fix(t: t, position: missed ? position : route.point(at: s), accuracy: 5, speed: 11,
                               heading: missed ? bearing : route.bearing(at: s)))
            if engine.isOffRoute { return second }
        }
        return nil
    }

    @Test func missingATurnAt40KmhIsNoticedWithin3s() {
        #expect((secondsToLeaveAtTurn(0, missed: true) ?? .max) <= 3)
    }

    @Test func turningTheWrongWayAt40KmhIsNoticedWithin3s() {
        #expect((secondsToLeaveAtTurn(270, missed: true) ?? .max) <= 3)
    }

    @Test func takingTheTurnAsPlannedNeverLeavesTheRoute() {
        #expect(secondsToLeaveAtTurn(90, missed: false) == nil)
    }

    @Test func aFastCourseOffTheRouteNeedsTheOffsetToKeepGrowing() {
        var detector = OffRouteDetector(options: .driving)
        let beside = OffRouteInput(offset: 25, accuracy: 5, speed: 12, courseError: 70, s: 200, distanceToManeuver: 500)
        for _ in 1...3 { check(!detector.update(beside)) }
    }

    @Test func theTurnOffRuleWaitsOutsideAManeuversZone() {
        var detector = OffRouteDetector(options: .driving)
        var turning = OffRouteInput(offset: 21, accuracy: 5, speed: 12, courseError: 70, s: 200, distanceToManeuver: 20)
        check(!detector.update(turning))
        turning.offset = 24
        check(!detector.update(turning))
    }

    @Test func walkingAndCyclingDontUseTheTurnOffRule() {
        #expect(OffRouteOptions.walking.turnOffSpeed == .infinity)
        #expect(OffRouteOptions.cycling.turnOffSpeed == .infinity)
    }
}
