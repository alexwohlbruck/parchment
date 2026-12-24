import Foundation
import Testing
@testable import ParchmentKit

/// Android's FixGateTest, RoadMatcherTest and TunnelCoastTest: the same traces, the same thresholds.
private let origin = Coordinates(lat: 35.2271, lng: -80.8431)

private func at(_ east: Double, _ north: Double) -> Coordinates { LocalMetres.offset(origin, east: east, north: north) }

private func fix(_ t: Int, _ east: Double, _ north: Double, accuracy: Double = 5, speed: Double? = nil, heading: Double? = nil) -> Fix {
    Fix(t: Double(t), position: at(east, north), accuracy: accuracy, speed: speed, heading: heading)
}

private func error(_ gate: FixGate, _ t: Int, _ east: Double, _ north: Double) -> Double {
    Geodesy.distanceMeters(gate.estimate(Double(t))!.position, at(east, north))
}

struct FixGateTests {
    @Test func aSingleFix500mOffIsThrownOut() {
        let gate = FixGate()
        for t in 0...30 {
            let north = 20.0 * Double(t)
            let verdict = gate.push(fix(t, t == 12 ? 500 : 0, north, accuracy: 8, speed: 20, heading: 0))
            #expect(verdict == (t == 12 ? .implausible : .accepted))
            #expect(error(gate, t, 0, north) < 5)
        }
    }

    @Test func coarseNetworkFixesNeverPullThePuck() {
        let gate = FixGate()
        for t in 0...40 {
            let north = 15.0 * Double(t)
            let network = t % 4 == 3
            let verdict = gate.push(network ? fix(t, -300, north + 200, accuracy: 150) : fix(t, 0, north, speed: 15, heading: 0))
            if network { #expect(verdict == .coarse) }
            #expect(error(gate, t, 0, north) < 5)
        }
    }

    @Test func aDuplicateOrOutOfOrderFixIsStale() {
        let gate = FixGate()
        gate.push(fix(10, 0, 0))
        #expect(gate.push(fix(10, 3, 0)) == .stale)
        #expect(gate.push(fix(9, 3, 0)) == .stale)
    }

    @Test func aCourseFlippedAtHighwaySpeedIsRejected() {
        let gate = FixGate()
        for t in 0...10 { gate.push(fix(t, 0, 30 * Double(t), speed: 30, heading: 0)) }
        #expect(gate.push(fix(11, 0, 300, speed: 30, heading: 180)) == .implausible)
        #expect(gate.push(fix(12, 0, 360, speed: 30, heading: 0)) == .accepted)
    }

    @Test func smoothsANoisyHighwayTraceAt30mps() {
        let gate = FixGate()
        var random = SeededRandom(seed: 7)
        var east = 0.0, north = 0.0, raw = 0.0, filtered = 0.0, worst = 0.0
        let rho = exp(-1 / 8.0), drive = (1 - rho * rho).squareRoot() * 4
        for t in 0...180 {
            east = rho * east + drive * random.gaussian()
            north = rho * north + drive * random.gaussian()
            let truth = at(0, 30 * Double(t))
            let noisy = LocalMetres.offset(truth, east: east, north: north)
            gate.push(Fix(t: Double(t), position: noisy, accuracy: 5, speed: 30 + 0.3 * random.gaussian(), heading: 4 * random.gaussian()))
            guard t >= 10 else { continue }
            let e = Geodesy.distanceMeters(truth, gate.estimate(Double(t))!.position)
            raw += pow(Geodesy.distanceMeters(truth, noisy), 2)
            filtered += e * e
            worst = max(worst, e)
        }
        #expect(filtered < raw)
        #expect(worst < 15)
    }

    @Test func fixesThatKeepAgreeingSomewhereNewReanchor() {
        let gate = FixGate()
        gate.push(fix(0, 0, 0, accuracy: 10, speed: 0))
        #expect(gate.push(fix(1, 300, 0, accuracy: 8, speed: 0)) == .implausible)
        #expect(gate.push(fix(2, 301, 1, accuracy: 8, speed: 0)) == .implausible)
        #expect(gate.push(fix(3, 300, 2, accuracy: 8, speed: 0)) == .reanchored)
        #expect(error(gate, 3, 300, 2) < 1)
    }

    @Test func aMinuteOfTunnelIsDeadReckonedAndLandsOnTheFirstGoodFix() {
        let gate = FixGate()
        for t in 0...20 { gate.push(fix(t, 0, 30 * Double(t), speed: 30, heading: 0)) }
        let exit = 80
        #expect(gate.estimate(Double(exit))!.estimated)
        #expect(error(gate, exit, 0, 30 * Double(exit)) < 100)
        #expect(gate.push(fix(exit, 400, 30 * Double(exit), accuracy: 60)) == .coarse)
        #expect(gate.push(fix(exit + 1, 0, 30 * Double(exit + 1), accuracy: 8, speed: 30, heading: 0)) == .accepted)
        #expect(error(gate, exit + 1, 0, 30 * Double(exit + 1)) < 10)
    }

    @Test func theCarsSpeedometerCarriesTheTunnel() {
        let gate = FixGate()
        for t in 0...20 { gate.push(fix(t, 0, 30 * Double(t), speed: 30, heading: 0)) }
        for t in 21...80 { gate.pushSpeed(t: Double(t), speed: 15) }
        #expect(error(gate, 80, 0, 600 + 15 * 60) < 100)
    }

    @Test func deadReckoningStopsAfterItsLimit() {
        let gate = FixGate()
        for t in 0...20 { gate.push(fix(t, 0, 30 * Double(t), speed: 30, heading: 0)) }
        #expect(Geodesy.distanceMeters(gate.estimate(110)!.position, gate.estimate(320)!.position) < 0.01)
    }

    @Test func middlingFixesAfterAGapAtSpeedWinOnceTheyAgree() {
        let gate = FixGate()
        for t in 0...10 { gate.push(fix(t, 0, 13 * Double(t), speed: 13, heading: 0)) }
        let verdicts = (20...23).map { gate.push(fix($0, 130, 130, accuracy: 35, speed: 0)) }
        #expect(verdicts.contains(.reanchored))
        #expect(error(gate, 23, 130, 130) < 10)
    }

    @Test func sparseMiddlingFixesOnFootAreAllTaken() {
        let gate = FixGate()
        for i in 0...10 { #expect(gate.push(fix(i * 12, 0, 16 * Double(i), accuracy: 40, speed: 1.3, heading: 0)) == .accepted) }
    }

    @Test func aRoughFirstPositionGivesWayToBetterOnes() {
        let gate = FixGate()
        gate.push(fix(0, 900, 0, accuracy: 1400))
        #expect(gate.push(fix(1, 100, 0, accuracy: 150)) == .accepted)
        #expect(gate.push(fix(2, 0, 0, accuracy: 10)) == .accepted)
        #expect(error(gate, 2, 0, 0) < 20)
    }

    @Test func aCellTowerFixAfterALongSilenceDoesNotMoveTheCar() {
        let gate = FixGate()
        gate.push(fix(0, 0, 0, speed: 0))
        #expect(gate.push(fix(200, 700, 0, accuracy: 1500)) == .coarse)
        #expect(error(gate, 200, 0, 0) < 1)
    }

    @Test func aSlowCarLosingItsFixesInAGarageStaysPut() {
        let gate = FixGate()
        for t in 0...10 { gate.push(fix(t, 0, 5 * Double(t), speed: 5, heading: 0)) }
        #expect(error(gate, 90, 0, 50) < 60)
    }

    @Test func deadReckoningFollowsABendInItsRoad() throws {
        let bend = (0...90).map { deg in
            let a = Double(deg) * .pi / 180
            return at(1000 * (1 - cos(a)), 300 + 1000 * sin(a))
        }
        let road = Road(points: [at(0, 0)] + bend)
        let gate = FixGate(), matcher = RoadMatcher()
        for t in 0...10 {
            gate.push(fix(t, 0, 25 * Double(t), speed: 25, heading: 0))
            _ = matcher.match(gate.estimate(Double(t))!, roads: [road])
        }
        for t in 11...60 {
            let snap = try #require(matcher.match(gate.estimate(Double(t))!, roads: [road]))
            #expect(snap.offset < 5)
            gate.follow(Double(t), position: snap.position, bearing: snap.bearing)
        }
        #expect(LocalMetres.between(origin, gate.estimate(60)!.position).east > 400)
    }
}

struct RoadMatcherTests {
    private let grid = [
        Road(points: [at(0, -500), at(0, 1000), at(0, 2000)]),
        Road(points: [at(80, -500), at(80, 2000)]),
        Road(points: [at(-500, 1000), at(0, 1000), at(500, 1000)]),
    ]

    private func tracked(_ t: Int, _ east: Double, _ north: Double, _ speed: Double, _ heading: Double?, accuracy: Double = 5) -> TrackedPosition {
        TrackedPosition(t: Double(t), position: at(east, north), speed: speed, heading: heading, sigma: 4, accuracy: accuracy, estimated: false)
    }

    private func local(_ c: Coordinates) -> (east: Double, north: Double) { LocalMetres.between(origin, c) }

    @Test func holdsMainStreetThroughMultipathDrift() {
        let gate = FixGate(), matcher = RoadMatcher()
        for t in 0...40 {
            let drift = (10...30).contains(t) ? 28 * sin(.pi * Double(t - 10) / 20) : 0
            gate.push(Fix(t: Double(t), position: at(drift, 12 * Double(t)), accuracy: 20, speed: 12, heading: 0))
            let snap = matcher.match(gate.estimate(Double(t))!, roads: grid)
            #expect(snap.map { abs(local($0.position).east) < 0.5 } == true)
        }
    }

    @Test func turnsOntoTheCrossStreet() {
        let matcher = RoadMatcher()
        for t in 0...5 { _ = matcher.match(tracked(t, 2, 900 + 10 * Double(t), 10, 0), roads: grid) }
        for t in 6...10 {
            let snap = matcher.match(tracked(t, 10 * Double(t - 5), 1003, 10, 90), roads: grid)
            #expect(snap.map { abs(local($0.position).north - 1000) < 0.5 && abs($0.bearing - 90) < 1 } == true)
        }
    }

    @Test func keepsAHighwayPuckOnItsOwnCarriageway() {
        let northbound = Road(points: [at(0, 0), at(0, 5000)], oneway: 1)
        let southbound = Road(points: [at(12, 5000), at(12, 0)], oneway: 1)
        let matcher = RoadMatcher()
        for t in 0...30 {
            let snap = matcher.match(tracked(t, 5, 4000 - 30 * Double(t), 30, 180, accuracy: 8), roads: [northbound, southbound])
            #expect(snap.map { abs(local($0.position).east - 12) < 0.5 && abs($0.bearing - 180) < 1 } == true)
        }
    }

    @Test func letsGoOnTurningIntoACarPark() {
        let matcher = RoadMatcher()
        for t in 0...10 { #expect(matcher.match(tracked(t, 1, 10 * Double(t), 10, 0), roads: grid) != nil) }
        #expect(matcher.match(tracked(11, 6, 102, 4, 90), roads: grid) == nil)
        for t in 12...30 { #expect(matcher.match(tracked(t, 6 + 2 * Double(t - 11), 102, 2, 90), roads: grid) == nil) }
        #expect(matcher.match(tracked(31, 9, 102, 0, nil), roads: grid) == nil)
        #expect(RoadMatcher().match(tracked(0, 8, 200, 0, nil), roads: grid) == nil)
    }

    @Test func waitsAtARedLightOnItsRoad() {
        let matcher = RoadMatcher()
        for t in 0...5 { _ = matcher.match(tracked(t, 1, 10 * Double(t), 10, 0), roads: grid) }
        for t in 6...20 {
            #expect(matcher.match(tracked(t, 6, 52, 0, nil), roads: grid).map { abs(local($0.position).east) < 0.5 } == true)
        }
    }

    @Test func staysOnItsRoadAtARedLightThroughMultipath() {
        let matcher = RoadMatcher()
        for t in 0...5 { _ = matcher.match(tracked(t, 1, 10 * Double(t), 10, 0, accuracy: 25), roads: grid) }
        for t in 6...20 {
            #expect(matcher.match(tracked(t, 20, 52, 0, nil, accuracy: 25), roads: grid).map { abs(local($0.position).east) < 0.5 } == true)
        }
    }

    @Test func parkingAislesAreNeverRoads() {
        #expect(Road.isDrivable(roadClass: "minor", service: nil))
        #expect(!Road.isDrivable(roadClass: "service", service: "parking_aisle"))
        #expect(!Road.isDrivable(roadClass: "service", service: "driveway"))
        #expect(!Road.isDrivable(roadClass: "path", service: nil))
    }
}

struct TunnelCoastTests {
    private let route: NavRoute = {
        let line = GuidanceFixtures.polyline([(0, 5000)])
        return NavRoute([NavSegmentInput(
            mode: "driving", geometry: line,
            instructions: [GuidanceFixtures.instruction("start", line[0], distance: 5000, duration: 170),
                           GuidanceFixtures.instruction("destination", line[line.count - 1])],
            edgeSegments: [NavEdge(startDistance: 0, endDistance: 400, speedLimit: 110),
                           NavEdge(startDistance: 400, endDistance: 3500, roadEnvironment: "tunnel", speedLimit: 110),
                           NavEdge(startDistance: 3500, endDistance: 5000, speedLimit: 110)]
        )])
    }()

    private func drive(_ engine: GuidanceEngine, _ from: Int, _ to: Int) {
        for t in from...to { engine.pushFix(Fix(t: Double(t), position: route.point(at: 30 * Double(t)), accuracy: 5, speed: 30, heading: 0)) }
    }

    @Test func holdsTheEntrySpeedThroughAMinuteOfTunnel() {
        let engine = GuidanceEngine(route)
        drive(engine, 0, 15)
        let puck = engine.sample(75)!
        #expect(puck.estimated)
        #expect(abs(puck.s - 30 * 75) < 100)
        drive(engine, 76, 80)
        #expect(abs(engine.sample(80)!.s - 30 * 80) < 20)
    }

    @Test func followsTheCarsSpeedometerInTheTunnel() {
        let engine = GuidanceEngine(route)
        drive(engine, 0, 15)
        for t in 16...75 { engine.pushCarSpeed(t: Double(t), speed: 15) }
        #expect(abs(engine.sample(75)!.s - (450 + 15 * 60)) < 100)
    }

    @Test func coastingHoldsTheEntrySpeedThenDecays() {
        let input = DeadReckoning.CoastInput(mode: "driving", speed: 30, lostFor: 60, stepSpeed: nil, still: true, tunnel: true)
        #expect(DeadReckoning.coastSpeed(input).speed == 30)
        var capped = input
        capped.maxSpeed = 20
        #expect(DeadReckoning.coastSpeed(capped).speed == 20)
        var car = input
        car.carSpeed = 12
        #expect(DeadReckoning.coastSpeed(car).speed == 12)
        var long = input
        long.lostFor = 400
        #expect(DeadReckoning.coastSpeed(long).speed < 10)
    }
}
