import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private func at(_ pairs: (Double, Double)...) -> [VehicleMotion.PathFix] {
    pairs.map { VehicleMotion.PathFix(dist: $0.0, timestampMs: $0.1 * 1000) }
}

struct VehicleMotionTests {
    @Test func confidenceNeedsThreeFixesAgreeingOnSpeed() {
        #expect(VehicleMotion.confidence([]) == 0)
        #expect(VehicleMotion.confidence(at((0, 0))) == 0)
        #expect(VehicleMotion.confidence(at((0, 0), (50, 5))) == VehicleMotion.lowConfidence)
        #expect(VehicleMotion.confidence(at((0, 0), (50, 5), (95, 10))) == VehicleMotion.highConfidence)
        #expect(VehicleMotion.confidence(at((0, 0), (10, 5), (90, 10))) == VehicleMotion.lowConfidence)
        #expect(VehicleMotion.confidence(at((0, 0), (50, 5), (40, 10))) == VehicleMotion.lowConfidence)
        #expect(VehicleMotion.confidence(at((500, 0), (0, 5), (50, 10), (100, 15))) == VehicleMotion.highConfidence)
    }

    @Test func measuredSpeedReadsTheLastStepNeverNegative() {
        #expect(VehicleMotion.measuredSpeed(at((0, 0), (50, 5), (80, 10))) == 6)
        #expect(VehicleMotion.measuredSpeed(at((50, 0), (40, 5))) == 0)
        #expect(VehicleMotion.measuredSpeed(at((0, 0), (5, 0.5))) == nil)
    }

    @Test func arrivalSpeedIsTimedFromTheFix() {
        #expect(VehicleMotion.arrivalSpeed(toStop: 300, fixMs: 1_000, arrivalMs: 31_000) == 10)
        #expect(VehicleMotion.arrivalSpeed(toStop: 300, fixMs: 0, arrivalMs: 1_000) == nil)
        #expect(VehicleMotion.arrivalSpeed(toStop: 0, fixMs: 0, arrivalMs: 30_000) == nil)
    }

    @Test func nextSpeedPrefersArrivalsAndCapsAtTheModeLimit() {
        let speed = { (arrival: Double?) in
            VehicleMotion.nextSpeed(previous: 10, arrival: arrival, measured: 20, feedReportsSpeed: true, maxSpeed: 25)
        }
        #expect(abs(speed(5) - 7) < 1e-9)
        #expect(abs(speed(nil) - 13) < 1e-9)
        #expect(speed(100) == 25)
    }

    @Test func correctionGlidesHoldsOrJumps() {
        #expect(VehicleMotion.correction(30) == .glide)
        #expect(VehicleMotion.correction(-40) == .hold)
        #expect(VehicleMotion.correction(-VehicleMotion.maxHoldMeters - 1) == .jump)
    }

    @Test func freeSpaceFixesReadProgressAlongTheHeading() {
        let north = { (m: Double, sec: Double) in VehicleMotion.Fix(point: Coordinates(lat: m / 111_195, lng: 0), timestampMs: sec * 1000) }
        #expect(abs(VehicleMotion.signedProgress(north(100, 0).point, north(0, 0).point, heading: 0) + 100) < 1)
        let fixes = VehicleMotion.alongTrack([north(0, 0), north(50, 5), north(100, 10)])
        #expect(fixes.map { $0.dist.rounded() } == [0, 50, 100])
        #expect(VehicleMotion.confidence(fixes) == VehicleMotion.highConfidence)
        var history = [north(0, 0)]
        for i in 1..<6 { history = VehicleMotion.push(history, north(Double(i) * 10, Double(i))) }
        #expect(history.count == 3 && history[0].timestampMs == 3000)
    }
}

struct VehicleTracksTests {
    private let shape = Polyline([0, 0.001, 0.002, 0.003, 0.004].map { Coordinates(lat: 0, lng: $0) })
    private let t0 = 1_700_000_000_000.0

    private func sample(_ lng: Double, _ sec: Double, speed: Double? = nil, heading: Double? = nil) -> VehicleTracks.Sample {
        VehicleTracks.Sample(point: Coordinates(lat: 0, lng: lng), timestampMs: t0 + sec * 1000, speed: speed, heading: heading, routeType: 3)
    }

    @Test func theFirstFixSitsOnTheShapeWithoutMoving() {
        let track = VehicleTracks.constrained(nil, sample(0.001, 0, speed: 99), shape: shape, now: t0, stops: [])
        #expect(track.transitionDurationMs == 0 && track.confidence == 0 && track.smoothedSpeed == 25)
        #expect(abs(track.targetDist - 111.2) < 0.5)
        #expect(abs(VehicleTracks.predict(track, t0 + 30_000).lng - 0.001) < 1e-6)
    }

    @Test func aFixAheadIsGlidedToOverTheGapBetweenFixes() {
        let first = VehicleTracks.constrained(nil, sample(0.001, 0), shape: shape, now: t0, stops: [])
        let second = VehicleTracks.constrained(first, sample(0.002, 10), shape: shape, now: t0 + 10_000, stops: [])
        #expect(abs(second.fromDist - first.targetDist) < 1e-3)
        #expect(second.transitionDurationMs == 10_000)
        let mid = VehicleTracks.predict(second, t0 + 15_000).lng
        #expect(mid > 0.0014 && mid < 0.0016)
        for ms in stride(from: 15_000.0, to: 20_000, by: 16) { _ = VehicleTracks.predict(second, t0 + ms) }
        #expect(abs(VehicleTracks.predict(second, t0 + 20_000).lng - 0.002) < 1e-5)
    }

    @Test func neverRunsBackwardsOrPastTheEndOfTheShape() {
        let first = VehicleTracks.constrained(nil, sample(0.001, 0), shape: shape, now: t0, stops: [])
        let second = VehicleTracks.constrained(first, sample(0.0039, 10), shape: shape, now: t0 + 10_000, stops: [])
        var last = -Double.infinity
        for t in stride(from: 10.0, through: 120, by: 5) {
            let lng = VehicleTracks.predict(second, t0 + t * 1000).lng
            #expect(lng >= last - 1e-12 && lng <= 0.004 + 1e-9)
            last = lng
        }
    }

    @Test func aFreeTrackHoldsItsFirstFixThenBlendsTowardTheNext() {
        let first = VehicleTracks.free(nil, sample(0.001, 0, heading: 90), now: t0)
        #expect(VehicleTracks.predict(first, t0 + 5_000) == Coordinates(lat: 0, lng: 0.001))
        let second = VehicleTracks.free(first, sample(0.002, 10, heading: 90), now: t0 + 10_000)
        #expect(second.confidence <= 0.5)
        #expect(VehicleTracks.predict(second, t0 + 12_000).lng > 0.001)
    }

    @Test func stopsMatchByIdOrEitherSideOfADirectionSuffix() {
        let stops = [VehicleTracks.ShapeStop(stopId: "101", point: Coordinates(lat: 0, lng: 0.002))]
        for id in ["101", "101N", "10"] {
            #expect(abs((VehicleTracks.stopDistance(stops, id: id, shape: shape) ?? 0) - 222.4) < 0.5)
        }
        #expect(VehicleTracks.stopDistance(stops, id: "999", shape: shape) == nil)
        #expect(VehicleTracks.stopDistance(stops, id: nil, shape: shape) == nil)
        #expect(VehicleTracks.stopDistance([], id: "101", shape: shape) == nil)
    }

    @Test func aTrackSetKeepsATrackPerVehicleAcrossPolls() {
        let set = VehicleTrackSet()
        set.addShape(feedId: "f", routeId: "r", coordinates: shape.points.map { [$0.lng, $0.lat] })
        let vehicle = { (lng: Double, sec: Double) in
            TransitVehiclePosition(vehicleId: "v", routeId: "r", feedId: "f", position: .init(lat: 0, lng: lng),
                                   timestamp: ISODate.format(Date(timeIntervalSince1970: (self.t0 + sec * 1000) / 1000)))
        }
        #expect(set.update([vehicle(0.001, 0)], now: t0).isEmpty)
        set.update([vehicle(0.002, 10)], now: t0 + 10_000)
        let mid = set.positions(now: t0 + 15_000)["v"]?.lng ?? 0
        #expect(mid > 0.0014 && mid < 0.0016)
        set.update([], now: t0 + 20_000)
        #expect(set.ids.isEmpty)
    }
}

struct RouteProjectionTests {
    private let stops = (0..<4).map { i in
        TransitRouteDetail.Stop(stopId: "\(i)", stopName: "\(i)", lat: Double(i) * 0.01, lng: 0, distanceAlongRoute: Double(i) * 1000)
    }
    private let shape: [[Double]] = [[0, 0], [0, 0.03]]

    private func vehicle(_ lat: Double, bearing: Double? = nil) -> TransitVehiclePosition {
        TransitVehiclePosition(vehicleId: "v1", feedId: "f", position: .init(lat: lat, lng: 0), bearing: bearing, timestamp: "")
    }

    @Test func directionComesFromTheBearingAgainstTheStopOrder() {
        let a = stops[0].point, b = stops[1].point
        #expect(RouteProjection.isForward(nil, from: a, to: b))
        #expect(RouteProjection.isForward(0, from: a, to: b))
        #expect(!RouteProjection.isForward(180, from: a, to: b))
        #expect(!RouteProjection.isForward(90, from: a, to: b))
        #expect(RouteProjection.isForward(359, from: a, to: b))
    }

    @Test func distanceAlongComesFromTheShapeElseTheNearestStop() {
        #expect(RouteProjection.alongShape(Coordinates(lat: 0.0201, lng: 0), coordinates: nil, stops: stops) == 2000)
        #expect(abs(RouteProjection.alongShape(Coordinates(lat: 0.015, lng: 0), coordinates: shape, stops: stops) - 1500) < 1)
        #expect(abs(RouteProjection.alongShape(Coordinates(lat: 0.05, lng: 0), coordinates: shape, stops: stops) - 3000) < 1)
    }

    @Test func placesAVehicleBetweenTheStopsThatBracketIt() throws {
        #expect(RouteProjection.project(vehicle(0), stops: Array(stops.prefix(1))) == nil)
        let bare = try #require(RouteProjection.project(vehicle(0.015, bearing: 0), stops: stops))
        #expect(bare.distanceAlongRoute == 1000 && bare.fractionBetweenStops == 0)
        let placed = try #require(RouteProjection.project(vehicle(0.015, bearing: 0), stops: stops, coordinates: shape))
        #expect(placed.nearestStopIndex == 2 && abs(placed.fractionBetweenStops - 0.5) < 0.01 && placed.isForwardDirection)
        #expect(abs((RouteProjection.project(vehicle(0, bearing: 0), stops: stops, coordinates: shape)?.routeFraction ?? 1)) < 1e-5)
        #expect(abs((RouteProjection.project(vehicle(0.03, bearing: 0), stops: stops, coordinates: shape)?.routeFraction ?? 0) - 1) < 1e-5)
        let past = try #require(RouteProjection.project(vehicle(0.09, bearing: 0), stops: stops, coordinates: shape))
        #expect(past.routeFraction >= 0 && past.routeFraction <= 1)
        #expect(RouteProjection.project(vehicle(0.015, bearing: 180), stops: stops, coordinates: shape)?.isForwardDirection == false)
    }

    @Test func listsOnlyTheShownDirectionInDisplayOrder() {
        let vehicles = [vehicle(0.025, bearing: 0), vehicle(0.005, bearing: 0), vehicle(0.015, bearing: 180)]
            .enumerated().map { i, v in var v = v; v.vehicleId = "\(i)"; return v }
        #expect(RouteProjection.onRoute(vehicles, stops: stops, coordinates: shape, reversed: false).map(\.vehicle.vehicleId) == ["1", "0"])
        let back = RouteProjection.onRoute(vehicles, stops: stops, coordinates: shape, reversed: true)
        #expect(back.map(\.vehicle.vehicleId) == ["2"] && abs(back[0].routeFraction - 0.5) < 0.01)
    }
}
