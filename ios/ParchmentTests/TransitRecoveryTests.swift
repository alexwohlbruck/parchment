import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's ride-estimator, run-choices, missed-recovery, better-itinerary and station-progress tests.
private typealias F = GuidanceFixtures

private func ms(_ iso: String) -> Double { (ISODate.parse(iso)!.timeIntervalSince1970 * 1000).rounded() }

struct RideEstimatorTests {
    private static let walk = F.polyline([(0, 300)])
    private static let ride = F.polyline([(90, 3000)], from: walk.last!)
    private static let route = NavRoute([
        NavSegmentInput(mode: "walking", geometry: walk),
        NavSegmentInput(mode: "transit", geometry: ride),
        NavSegmentInput(mode: "walking", geometry: F.polyline([(0, 200)], from: ride.last!)),
    ])
    private static let t0 = ms("2026-10-29T12:00:00Z")
    private static let hopMs = 120_000.0
    private static let dwellMs = 30_000.0
    private static let names = ["Ash", "Birch", "Cedar", "Dogwood", "Elm", "Fir"]
    private static func at(_ k: Int) -> Double { 300 + Double(k) * 600 }
    private static func arrive(_ k: Int) -> Double { t0 + Double(k) * hopMs }

    private static let segments: [TransitSegmentInput] = [
        TransitSegmentInput(mode: "walking"),
        TransitSegmentInput(
            mode: "transit", startMs: t0,
            departureStop: TransitStopInput(name: names[0], location: route.point(at: at(0)), departureMs: t0),
            arrivalStop: TransitStopInput(name: names[5], location: route.point(at: at(5)), arrivalMs: arrive(5)),
            intermediateStops: (1...4).map {
                TransitStopInput(name: names[$0], location: route.point(at: at($0)), arrivalMs: arrive($0), departureMs: arrive($0) + dwellMs)
            }
        ),
        TransitSegmentInput(mode: "walking"),
    ]
    private static let rides: [[RideStop]?] = [nil, TransitProgress.rideStops(route, segmentIndex: 1, segment: segments[1]), nil]
    private static let stops = rides[1]!

    private struct Trip {
        /// When the vehicle actually reaches each stop and leaves it; leaving on arrival runs straight through.
        var times: [(arrive: Double, depart: Double)]
        /// GPS is available outside these spans.
        var outages: [(from: Double, to: Double)] = []
        var motion = false
        var realtime = false
    }

    private static func truth(_ trip: Trip, _ t: Double) -> (s: Double, still: Bool) {
        let times = trip.times
        if t <= times[0].depart { return (at(0), true) }
        for k in 0..<(times.count - 1) {
            if t <= times[k].depart { return (at(k), times[k].depart > times[k].arrive) }
            if t < times[k + 1].arrive {
                let f = (t - times[k].depart) / (times[k + 1].arrive - times[k].depart)
                return (at(k) + f * 600, false)
            }
        }
        return (at(5), true)
    }

    private static func onTime(_ k: Int) -> (arrive: Double, depart: Double) { (arrive(k), k == 0 ? t0 : arrive(k) + dwellMs) }

    private static func puck(_ s: Double, snapped: Bool) -> PuckState {
        PuckState(position: route.point(at: s), bearing: 90, s: s, speed: 0, snapped: snapped, stepIndex: route.stepIndex(at: s), estimated: false)
    }

    private static func stage(_ puck: PuckState, _ estimate: RideEstimate, _ t: Double) -> TransitStage? {
        RideEstimator.estimatedStage(
            TransitProgress.stage(route, segments: segments, rides: rides, puck: RideEstimator.estimatedPuck(puck, estimate), nowMs: t), estimate)
    }

    /// Ticks once a second from boarding, as the store does once a ride is underway.
    private static func replay(_ trip: Trip) -> (events: [TransitEvent: Double], countdown: [(t: Double, stopsLeft: Int)]) {
        let boarded = trip.times[0].depart + 10_000
        let estimator = RideEstimator(stops, start: (truth(trip, boarded).s, boarded), realtime: trip.realtime)
        var events: [TransitEvent: Double] = [:]
        var countdown: [(t: Double, stopsLeft: Int)] = []
        var t = boarded
        while t <= trip.times[trip.times.count - 1].arrive + 20_000 {
            let actual = truth(trip, t)
            let covered = trip.outages.contains { t >= $0.from && t < $0.to }
            let fix = covered ? nil : RideFix(t: t, s: actual.s, accuracy: 5, offset: 0)
            let estimate = estimator.update(RideObservation(now: t, fix: fix, still: trip.motion ? actual.still : nil))
            if let current = stage(puck(actual.s, snapped: !covered), estimate, t) {
                if let ride = current.ride, countdown.last?.stopsLeft != ride.stopsLeft { countdown.append((t, ride.stopsLeft)) }
                if let event = TransitProgress.event(current), events[event] == nil { events[event] = t }
            }
            t += 1000
        }
        return (events, countdown)
    }

    private static let underground = [(from: t0 + 20_000, to: arrive(5) + 120_000)]
    private static func stopsLeft(_ countdown: [(t: Double, stopsLeft: Int)], at t: Double) -> Int? { countdown.last { $0.t <= t }?.stopsLeft }

    private typealias S = RideEstimatorTests

    @Test func countsTheStopsDownThroughATunnelOnTheTimetable() {
        let (events, countdown) = S.replay(Trip(times: (0...5).map(S.onTime), outages: S.underground, motion: true))
        #expect(countdown.map(\.stopsLeft) == [5, 4, 3, 2, 1])
        for (i, c) in countdown.dropFirst().enumerated() { #expect(abs(c.t - S.arrive(i + 1)) < 15_000) }
        #expect(events[.alightNext]! - S.arrive(4) < 15_000)
        #expect(events[.alightNow]! > S.arrive(5))
        #expect(events[.alightNow]! <= S.arrive(5) + RideEstimator.dwellMinMs + 2000)
        #expect(events[.missedStop] == nil)
    }

    @Test func carriesALateDeparturesDelayUndergroundAndDwellsKeepUpAsItGrows() {
        let late = { (k: Int) in 90_000 + Double(k) * 20_000 }
        let times = (0...5).map { k in (arrive: S.arrive(k) + late(k), depart: (k == 0 ? S.t0 : S.arrive(k) + S.dwellMs) + late(k)) }
        let (events, countdown) = S.replay(Trip(times: times, outages: [(S.t0 + late(0) + 20_000, S.arrive(5) + late(5) + 60_000)], motion: true))
        #expect(countdown.map(\.stopsLeft) == [5, 4, 3, 2, 1])
        for (i, c) in countdown.dropFirst().enumerated() { #expect(c.t > times[i + 1].arrive - 25_000) }
        #expect(events[.alightNext]! - times[4].arrive < 15_000)
        #expect(events[.alightNow]! > times[5].arrive)
        #expect(events[.alightNow]! <= times[5].arrive + RideEstimator.dwellMinMs + 2000)
        #expect(events[.missedStop] == nil)
    }

    @Test func anExpressRunningThroughAStopStillLandsOnTheRightOneByItsRealtimeTimetable() {
        let early = { (k: Int) in k >= 3 ? -S.dwellMs : 0 }
        var times = (0...5).map { k in (arrive: S.onTime(k).arrive + early(k), depart: S.onTime(k).depart + early(k)) }
        times[2] = (S.arrive(2), S.arrive(2))
        let (_, countdown) = S.replay(Trip(times: times, outages: S.underground, motion: true, realtime: true))
        #expect(countdown.map(\.stopsLeft) == [5, 4, 3, 2, 1])
        #expect(S.stopsLeft(countdown, at: times[3].depart - 1000) == 2)
        #expect(S.stopsLeft(countdown, at: times[4].depart - 1000) == 1)
    }

    @Test func withoutMotionSensorsTheTimetableCarriesItThenAFixOnResurfacingCorrectsIt() {
        let late = 150_000.0
        var times = (0...5).map { k in k == 0 ? S.onTime(0) : (arrive: S.arrive(k) + late, depart: S.arrive(k) + late + S.dwellMs) }
        times[0] = (S.t0, S.t0 + late)
        let surface = S.arrive(3) + late + 60_000
        let estimator = RideEstimator(S.stops, start: (S.at(0), S.t0))
        let actual = S.truth(Trip(times: times), surface).s
        let ahead = estimator.update(RideObservation(now: surface - 1000))
        #expect(ahead.s > actual + 600)
        #expect(!ahead.fresh)
        #expect(ahead.confidence < 0.5)
        let fixed = estimator.update(RideObservation(now: surface, fix: RideFix(t: surface, s: actual, accuracy: 8, offset: 3)))
        #expect(fixed.fresh)
        #expect(fixed.confidence == 1)
        #expect(abs(fixed.s - actual) < 0.5)
        #expect(estimator.update(RideObservation(now: surface + 20_000)).s < actual + 20_000 * (600 / 90_000) + 1)
    }

    @Test func aCoarseNetworkFixNearAStationSnapsToItStaleAndWildFixesAreIgnored() {
        let estimator = RideEstimator(S.stops, start: (S.at(0), S.t0))
        let now = S.arrive(3) + 10_000
        let before = estimator.update(RideObservation(now: now - 1000)).s
        #expect(estimator.update(RideObservation(now: now, fix: RideFix(t: now - 60_000, s: S.at(1), accuracy: 5, offset: 0))).s >= before)
        #expect(estimator.update(RideObservation(now: now, fix: RideFix(t: now, s: S.at(1), accuracy: 3000, offset: 0))).s >= before)
        let snapped = estimator.update(RideObservation(now: now + 1000, fix: RideFix(t: now + 1000, s: S.at(2) + 120, accuracy: 300, offset: 150)))
        #expect(snapped.s == S.stops[2].s)
        #expect(!snapped.fresh)
    }

    @Test func neverFlagsAMissedStopWhileOutOfSightThoughTheLastFixStrayedOffTheLine() {
        let estimator = RideEstimator(S.stops, start: (S.at(0), S.t0))
        let now = S.arrive(5) - 60_000
        let estimate = estimator.update(RideObservation(now: now))
        let strayed = S.puck(S.at(4), snapped: false)
        #expect(TransitProgress.stage(S.route, segments: S.segments, rides: S.rides, puck: strayed, nowMs: now)?.kind == "missed-stop")
        #expect(TransitProgress.stage(S.route, segments: S.segments, rides: S.rides, puck: RideEstimator.estimatedPuck(strayed, estimate), nowMs: now)?
            .kind == "riding")
    }

    @Test func aTrainHeldAtTheStopBeforeNeverSaysGetOffNowFromTheTimetableAlone() {
        let held = 300_000.0
        var times = (0...5).map { k in k < 5 ? S.onTime(k) : (arrive: S.arrive(5) + held, depart: S.arrive(5) + held) }
        times[4] = (S.arrive(4), S.arrive(4) + S.dwellMs + held)
        let estimator = RideEstimator(S.stops, start: (S.at(0), S.t0))
        var t = S.t0
        while t < times[5].arrive {
            let actual = S.truth(Trip(times: times), t)
            let fix = t < S.arrive(4) + 20_000 ? RideFix(t: t, s: actual.s, accuracy: 5, offset: 0) : nil
            let estimate = estimator.update(RideObservation(now: t, fix: fix, still: false))
            if let ride = S.stage(S.puck(actual.s, snapped: fix == nil), estimate, t)?.ride {
                #expect(!ride.alighting)
                if t > S.arrive(4) + S.dwellMs { #expect(ride.stopsLeft == 1) }
            }
            t += 1000
        }
        let at5 = times[5].arrive
        let estimate = estimator.update(RideObservation(now: at5, fix: RideFix(t: at5, s: S.at(5), accuracy: 8, offset: 2), still: false))
        #expect(S.stage(S.puck(S.at(5), snapped: false), estimate, at5)?.ride?.alighting == true)
    }

    @Test func theRealtimeVehiclePositionOutranksATimetableThatHasRunAhead() {
        let estimator = RideEstimator(S.stops, start: (S.at(0), S.t0))
        let now = S.arrive(4)
        #expect(estimator.update(RideObservation(now: now)).s > S.at(3))
        let behind = S.at(1) + 300
        let placed = estimator.update(RideObservation(now: now, vehicle: RideFix(t: now - 2000, s: behind, accuracy: RideEstimator.vehicleAccuracy, offset: 20)))
        #expect(placed.s < behind + 100)
        #expect(!placed.fresh)
        #expect(!placed.arrived)
    }

    @Test func arrivalFollowsTheRiderNotTheTimetableWhenTheTrainRunsLate() {
        let late = 240_000.0
        let estimator = RideEstimator(S.stops, start: (S.at(0), S.t0))
        let now = S.arrive(3) + late
        let estimate = estimator.update(RideObservation(now: now, fix: RideFix(t: now, s: S.at(3), accuracy: 5, offset: 0)))
        #expect(estimate.arrivalMs! - now >= S.arrive(5) - S.arrive(3) - S.dwellMs)
        #expect(abs(estimate.arrivalMs! - (S.arrive(5) + late)) < S.dwellMs + 1000)
    }

    @Test func reachingTheAlightingStopLeavesGettingOffToTheRider() {
        let estimator = RideEstimator(S.stops, start: (S.at(0), S.t0))
        let late = S.arrive(5) + 600_000
        let estimate = estimator.update(RideObservation(now: late))
        #expect(estimate.shownS < S.stops[5].s)
        let ride = S.stage(S.puck(S.at(2), snapped: false), estimate, late)?.ride
        #expect(ride?.stopsLeft == 1)
        #expect(ride?.alighting == false)
    }

    @Test func thePuckRestsOnTheLastStopReachedRatherThanGlidingBetweenThem() {
        let estimator = RideEstimator(S.stops, start: (S.at(0), S.t0))
        let midHop = estimator.update(RideObservation(now: S.arrive(2) + S.dwellMs + 60_000))
        #expect(midHop.s > S.at(2) + 200)
        #expect(midHop.shownS == S.stops[2].s)
    }

    @Test func certaintyFollowsFreshnessThenConfidence() {
        let estimate = RideEstimate(s: 0, confidence: 0.3, fresh: false, shownS: 0, arrived: false)
        #expect(RideEstimator.certainty(nil) == .live)
        #expect(RideEstimator.certainty(estimate) == .uncertain)
        var confident = estimate
        confident.confidence = 0.6
        #expect(RideEstimator.certainty(confident) == .estimated)
    }
}

struct RunChoicesTests {
    private let T = ms("2026-11-08T20:00:00Z")
    private func min(_ n: Double) -> Double { T + n * 60_000 }

    private func run(_ tripId: String, _ departs: Double, arrives: Double? = nil, untraced: Bool = false) -> VehicleCandidate {
        VehicleCandidate(tripId: tripId, line: "L", departureMs: min(departs),
                         calls: untraced ? [] : [VehicleCall(stop: "alight", timeMs: min(arrives ?? departs + 10))])
    }

    private func input(_ candidates: [VehicleCandidate], known: [String] = ["alight"], bookedTripId: String? = "booked", toStopSec: Double = 8 * 60,
                       walkSec: Double? = nil, walks: [String: Double] = [:]) -> RunChoiceInput {
        RunChoiceInput(set: CandidateSet(candidates: candidates, known: known), bookedTripId: bookedTripId, bookedMs: min(9), alightStop: "alight",
                       nowMs: T, toStopSec: toStopSec, runFactor: 1.6, walkSec: walkSec, walks: walks)
    }

    private func ids(_ choices: [RunChoice]) -> [String] { choices.map(\.candidate.tripId) }

    @Test func listsTheRunsInReachSoonestFirstTheBookedOneMarked() {
        let choices = RunChoices.choices(input([run("later", 14), run("booked", 9), run("after", 19)]))
        #expect(ids(choices) == ["booked", "later", "after"])
        #expect(choices.map(\.booked) == [true, false, false])
    }

    @Test func saysWhichRunsNeedARunToMakeAndTheWaitLeftAfterTheWalk() {
        let choices = RunChoices.choices(input([run("booked", 6), run("later", 14)]))
        #expect(choices.map(\.reach) == [.run, .ok])
        #expect(RunChoices.choices(input([run("booked", 14)]))[0].spareSec == 6 * 60)
    }

    @Test func keepsEarlierRunsOutOfReachAndDropsOnesAlreadyGone() {
        let choices = RunChoices.choices(input([run("gone", -1), run("far", 2), run("booked", 9)]))
        #expect(ids(choices) == ["far", "booked"])
        #expect(choices[0].reach == .unreachable)
    }

    @Test func skipsRunsThatPassTheStopTheRiderGetsOffAt() {
        let express = VehicleCandidate(tripId: "express", line: "L", departureMs: min(12), calls: [VehicleCall(stop: "mid", timeMs: min(15))])
        let choices = RunChoices.choices(input([run("booked", 9), express], known: ["mid", "alight"]))
        #expect(ids(choices) == ["booked"])
        #expect(choices[0].arrivalMs == min(19))
    }

    @Test func keepsARunThatCouldNotBeTracedDownTheLine() {
        let choices = RunChoices.choices(input([run("booked", 9), run("untraced", 12, untraced: true)]))
        #expect(ids(choices) == ["booked", "untraced"])
        #expect(choices[1].arrivalMs == nil)
    }

    @Test func withoutATripIdTheRunLeavingAtTheBookedTimeIsTheBookedOne() {
        #expect(RunChoices.choices(input([run("a", 9.5), run("b", 14)], bookedTripId: nil)).map(\.booked) == [true, false])
    }

    // A 4 to the planned stop, a 2 that leaves the route at "split" a stop before it.
    private func four(_ tripId: String, _ departs: Double) -> VehicleCandidate {
        VehicleCandidate(tripId: tripId, line: "4", departureMs: min(departs),
                         calls: [VehicleCall(stop: "split", timeMs: min(departs + 9)), VehicleCall(stop: "alight", timeMs: min(departs + 12))])
    }

    private func two(_ tripId: String, _ departs: Double) -> VehicleCandidate {
        VehicleCandidate(tripId: tripId, line: "2", departureMs: min(departs), calls: [VehicleCall(stop: "split", timeMs: min(departs + 9))])
    }

    private func early(_ candidates: [VehicleCandidate], walkSec: Double? = 3 * 60, walks: [String: Double] = ["split": 7 * 60]) -> [RunChoice] {
        RunChoices.choices(input(candidates, known: ["split", "alight"], walkSec: walkSec, walks: walks))
    }

    @Test func listsARunOffAStopEarlyWhenItReachesTheDoorNoLaterThanTheNextRunToTheStop() {
        let choices = early([four("booked", 9), two("two", 12), four("next", 36)])
        #expect(ids(choices) == ["booked", "two", "next"])
        #expect(choices[1].exit == EarlyExit(stop: "split", timeMs: min(21), walkSec: 7 * 60))
        #expect(choices[1].doorMs == min(28))
        #expect(choices[0].doorMs == min(24))
    }

    @Test func marksTheRunInReachThatGetsToTheDoorFirst() {
        let choices = early([four("gone", 2), two("two", 10), four("booked", 14)])
        #expect(choices.first { $0.soonest }?.candidate.tripId == "two")
        #expect(choices[0].reach == .unreachable)
    }

    @Test func leavesOutEarlyExitsThatAreSlowerUnknownOrTooLong() {
        #expect(ids(early([four("booked", 9), two("two", 11), four("next", 11.5)])) == ["booked", "next"])
        let candidates = [four("booked", 9), two("two", 12)]
        #expect(ids(early(candidates, walks: ["split": RunChoices.maxExitWalkSec + 60])) == ["booked"])
        #expect(ids(early(candidates, walks: [:])) == ["booked"])
        #expect(ids(early(candidates, walkSec: nil)) == ["booked"])
    }

    @Test func marksNothingSoonestWhenEveryRunGetsOffAtThePlannedStop() {
        #expect(!early([four("booked", 9), four("next", 20)]).contains { $0.soonest })
    }

    @Test func namesOnlyRunsToThePlannedStopAsTheOnesThatFollow() {
        #expect(ids(RunChoices.following(early([four("booked", 9), two("two", 12), four("next", 36)]), bookedMs: min(9))) == ["next"])
    }

    @Test func asksForTheWalkFromEachStopWhereARunLeavesTheRoute() {
        let set = CandidateSet(candidates: [four("a", 9), two("b", 12), two("c", 20)], known: ["split", "alight"])
        #expect(RunChoices.exitStops(set, alightStop: "alight") == ["split"])
    }

    @Test func followingNamesTheNextRunsAfterTheBookedOneButNotAnEarlierOne() {
        let choices = RunChoices.choices(input([run("booked", 9), run("later", 14), run("after", 19), run("last", 25)]))
        #expect(ids(RunChoices.following(choices, bookedMs: min(9))) == ["later", "after"])
        let sooner = RunChoices.choices(input([run("sooner", 9), run("booked", 14), run("later", 19)], toStopSec: 4 * 60))
        #expect(ids(RunChoices.following(sooner, bookedMs: min(14))) == ["later"])
    }
}

private struct Plan: Itinerary, Equatable {
    var segments: [TransitSegmentInput]
    var endMs: Double

    init(_ segments: TransitSegmentInput...) {
        self.segments = segments
        endMs = segments.last!.endMs!
    }
}

private let line = [Coordinates(lat: 0, lng: 0), Coordinates(lat: 0, lng: 0.001)]

struct MissedRecoveryTests {
    private let now = ms("2026-11-02T09:00:00Z")
    private func at(_ minutes: Double) -> Double { now + minutes * 60_000 }
    private func walk(_ end: Double) -> TransitSegmentInput { TransitSegmentInput(mode: "walking", endMs: at(end), geometry: line) }

    private func ride(_ name: String, _ from: String, _ to: String, _ start: Double, _ end: Double) -> TransitSegmentInput {
        TransitSegmentInput(mode: "transit", startMs: at(start), endMs: at(end), tripId: "\(name)@\(start)", lineName: name,
                            departureStop: TransitStopInput(name: from), arrivalStop: TransitStopInput(name: to), geometry: line)
    }

    // The 4 from Bergen St left at 9:00; the plan arrived at 9:30.
    private var missed: MissedRide {
        MissedRide(remaining: [ride("4", "Bergen St", "Wall St", -1, 25), walk(30)], missedMs: at(-1), plannedEndMs: at(30))
    }

    private func nextFour(_ start: Double) -> Plan { Plan(walk(1), ride("4", "Bergen St", "Wall St", start, start + 26), walk(start + 31)) }
    private func two(_ start: Double, _ end: Double) -> Plan { Plan(walk(3), ride("2", "Borough Hall", "Wall St", start, end - 4), walk(end)) }

    @Test func matchesTheSameLinesBetweenTheSameStopsWhateverTheRun() {
        #expect(MissedRecovery.ridesSameLines(missed.remaining, nextFour(6).segments))
        #expect(!MissedRecovery.ridesSameLines(missed.remaining, two(4, 30).segments))
        #expect(!MissedRecovery.ridesSameLines(missed.remaining, [ride("4", "Atlantic Av", "Wall St", 6, 30)]))
        #expect(!MissedRecovery.ridesSameLines(missed.remaining, [ride("4", "Bergen St", "Wall St", 6, 30), ride("J", "Broad St", "Canal St", 34, 40)]))
    }

    @Test func takesALineThePlanNamedAsInterchangeable() {
        var either = missed.remaining[0]
        either.routeOptions = ["4", "5"]
        #expect(MissedRecovery.ridesSameLines([either], [ride("5", "Bergen St", "Wall St", 6, 30)]))
    }

    @Test func prefersStopIdsOverNamesWhenBothHaveThem() {
        var planned = missed.remaining[0]
        planned.departureStop = TransitStopInput(id: "a", name: "Bergen St")
        var renamed = nextFour(6).segments[1]
        renamed.departureStop = TransitStopInput(id: "a", name: "Bergen Street")
        #expect(MissedRecovery.ridesSameLines([planned], [renamed]))
    }

    @Test func retimesOntoTheNextRunWhenNothingIsClearlySooner() {
        guard case .retime(let next) = MissedRecovery.classify(missed, candidates: [nextFour(6), two(4, 36)], nowMs: now) else {
            Issue.record("expected a retime"); return
        }
        #expect(next.departureMs == at(6))
        #expect(next.delayMs == 7 * 60_000)
    }

    @Test func recommendsAnotherPlanArrivingClearlySoonerKeepingTheNextRunAsTheFallback() {
        guard case .recommendSwitch(let next, let better) = MissedRecovery.classify(missed, candidates: [nextFour(6), two(2, 31)], nowMs: now) else {
            Issue.record("expected a recommended switch"); return
        }
        #expect(better.arrivalMs == at(31))
        #expect(next.arrivalMs == at(37))
    }

    @Test func neverOffersAPlanThatAddsASharedBike() {
        let bikeShare = Plan(walk(1), ride("2", "Borough Hall", "Wall St", 2, 12),
                             TransitSegmentInput(mode: "cycling", ownership: "shared", endMs: at(18), geometry: line))
        guard case .retime = MissedRecovery.classify(missed, candidates: [nextFour(6), bikeShare], nowMs: now) else {
            Issue.record("expected a retime"); return
        }
    }

    @Test func listsTheOptionsWhenTheNextRunIsFarBehindThemOrThereIsNone() {
        guard case .choose(let options) = MissedRecovery.classify(missed, candidates: [nextFour(30), two(2, 31), two(10, 40)], nowMs: now) else {
            Issue.record("expected a choice"); return
        }
        #expect(options.map(\.arrivalMs) == [at(31), at(40), at(61)])
        guard case .choose(let others) = MissedRecovery.classify(missed, candidates: [two(10, 40), two(2, 31)], nowMs: now) else {
            Issue.record("expected a choice"); return
        }
        #expect(others.map(\.arrivalMs) == [at(31), at(40)])
    }

    @Test func offersNothingForTheMissedRunItselfAGoneRunAShapelessPlanOrNoCandidates() {
        let planned = Plan(walk(0), ride("4", "Bergen St", "Wall St", -1, 25), walk(30))
        #expect(MissedRecovery.classify(missed, candidates: [planned], nowMs: at(-2)) == nil)
        #expect(MissedRecovery.classify(missed, candidates: [nextFour(6)], nowMs: at(7)) == nil)
        var shapeless = ride("4", "Bergen St", "Wall St", 6, 32)
        shapeless.geometry = []
        #expect(MissedRecovery.classify(missed, candidates: [Plan(walk(1), shapeless)], nowMs: now) == nil)
        #expect(MissedRecovery.classify(missed, candidates: [Plan](), nowMs: now) == nil)
    }
}

struct BetterItineraryTests {
    private let now = ms("2026-10-25T12:00:00Z")
    private func at(_ minutes: Double) -> Double { now + minutes * 60_000 }
    private func walk(_ end: Double) -> TransitSegmentInput { TransitSegmentInput(mode: "walking", endMs: at(end), geometry: line) }
    private func ride(_ name: String, _ end: Double) -> TransitSegmentInput {
        TransitSegmentInput(mode: "transit", endMs: at(end), tripId: "\(name)-trip", lineName: name, geometry: line)
    }
    private func shared(_ mode: String, _ end: Double) -> TransitSegmentInput {
        TransitSegmentInput(mode: mode, ownership: "shared", endMs: at(end), geometry: line)
    }
    private var current: [TransitSegmentInput] { [walk(5), ride("A", 30), walk(35)] }

    @Test func offersAPlanArrivingClearlySooner() {
        let offer = BetterItinerary.choose(current, [Plan(walk(4), ride("B", 20), walk(25))], nowMs: now)
        #expect(offer?.gainMs == 600_000)
        #expect(offer?.lines == ["B"])
    }

    @Test func ignoresASmallGainOrTheSamePlanFoundAgain() {
        #expect(BetterItinerary.choose(current, [Plan(walk(4), ride("B", 30), walk(33))], nowMs: now) == nil)
        #expect(BetterItinerary.choose(current, [Plan(walk(2), ride("A", 20), walk(25))], nowMs: now) == nil)
    }

    @Test func offersTheSameRideWithAQuickerWayOnFromIt() {
        let slowEnd = [walk(5), ride("A", 30), walk(32), shared("cycling", 50)]
        #expect(BetterItinerary.choose(slowEnd, [Plan(walk(5), ride("A", 30), walk(40))], nowMs: now)?.gainMs == 600_000)
    }

    @Test func picksTheBiggestGainAmongSeveral() {
        let offer = BetterItinerary.choose(current, [Plan(walk(4), ride("B", 25), walk(28)), Plan(walk(4), ride("C", 15), walk(20))], nowMs: now)
        #expect(offer?.lines == ["C"])
    }

    @Test func skipsACandidateWithASegmentItCannotFollow() {
        var shapeless = ride("B", 15)
        shapeless.geometry = []
        #expect(BetterItinerary.choose(current, [Plan(walk(4), shapeless, walk(20))], nowMs: now) == nil)
    }

    @Test func bringsInASharedVehicleOnlyWhenTheCurrentPlanAlreadyUsesOne() {
        #expect(BetterItinerary.choose(current, [Plan(walk(4), ride("B", 10), shared("cycling", 15))], nowMs: now) == nil)
        let sharing = [walk(5), ride("A", 30), shared("cycling", 45)]
        #expect(BetterItinerary.choose(sharing, [Plan(walk(4), ride("B", 15), shared("cycling", 25))], nowMs: now)?.lines == ["B"])
    }

    @Test func leavesALegWithABikeOrCarInItAlone() {
        let biking = [TransitSegmentInput(mode: "cycling", endMs: at(10), geometry: line), ride("A", 30)]
        #expect(BetterItinerary.choose(biking, [Plan(walk(4), ride("B", 15), walk(20))], nowMs: now) == nil)
    }

    @Test func isTransitOnlyWantsARideAndNothingPersonalToBringAlong() {
        #expect(BetterItinerary.isTransitOnly([walk(1), ride("A", 2)]))
        #expect(!BetterItinerary.isTransitOnly([walk(1)]))
        #expect(BetterItinerary.isTransitOnly([TransitSegmentInput(mode: "cycling", ownership: "shared"), ride("A", 2)]))
        #expect(!BetterItinerary.isTransitOnly([TransitSegmentInput(mode: "cycling", ownership: "personal"), ride("A", 2)]))
    }

    @Test func earliestTakesTheFirstToArriveWithoutAnUnusedSharedOrPersonalVehicle() {
        let scooter = Plan(walk(2), ride("B", 10), shared("scooter", 12))
        let late = Plan(walk(2), ride("C", 30), walk(34))
        #expect(BetterItinerary.earliest(current, [scooter, late]) == late)
        let drive = Plan(TransitSegmentInput(mode: "driving", endMs: at(10), geometry: line))
        let soon = Plan(walk(2), ride("B", 20), walk(24))
        #expect(BetterItinerary.earliest(current, [late, drive, soon]) == soon)
        #expect(BetterItinerary.earliest(current, [drive]) == nil)
    }
}

struct StationProgressTests {
    private typealias Tracker = StationProgressTracker

    private static func step(_ type: String, _ instruction: String, _ distance: Double, _ duration: Double, _ levelChange: Double? = nil) -> StationGuidance.Step {
        StationGuidance.Step(type: type, instruction: instruction, duration: duration, levelChange: levelChange, distance: distance)
    }

    private static func guide(_ steps: [StationGuidance.Step], departureMs: Double? = nil) -> StationGuideTarget {
        StationGuideTarget(key: "transfer:1", kind: .transfer, ride: 1,
                           walk: StationGuidance.Walk(estimate: false, seconds: steps.reduce(0) { $0 + $1.duration }, geometry: [[0, 0], [1, 1]], steps: steps),
                           departureMs: departureMs, spot: "middle")
    }

    private static let timesSq = guide([
        step("walk", "Follow signs for the 7", 60, 45),
        step("stairs", "Take the stairs down to the mezzanine", 10, 15, -1),
        step("platform", "Walk along the platform", 40, 30),
        step("board", "Board the 7", 0, 0),
    ])

    private static let fulton = guide([
        step("escalator", "Take the escalator up", 30, 45, 1),
        step("walk", "Walk through the passage to the A C", 120, 90),
        step("stairs", "Take the stairs down to the platform", 12, 15, -1),
        step("platform", "Walk to the middle of the platform", 30, 25),
        step("board", "Board the A", 0, 0),
    ])

    /// A rider with a phone, walking a station with no GPS, read the way the guidance store reads its sensors.
    private final class Rider {
        private static let seaLevelHPa = 1013.25
        private static let hz = 50.0
        private static let readingSec = 0.25

        private let guide: StationGuideTarget
        private let barometer: Bool
        private let stride: Double?
        private var pedometer = Pedometer()
        private var stillness = StillnessDetector()
        private var random = SeededRandom(seed: 11)
        private var t = 0.0
        private var lastReading = 0.0
        private var altitude = 0.0
        private(set) var state: StationProgress

        init(_ guide: StationGuideTarget, barometer: Bool = true, stride: Double? = nil) {
            self.guide = guide
            self.barometer = barometer
            self.stride = stride
            state = Tracker.start(guide, nowMs: 0)
        }

        @discardableResult func walk(_ metres: Double, speed: Double = 1.4) -> Rider { move(metres / speed, speed: speed, climbRate: 0) }

        /// Stairs, walked at `speed`, or an escalator or lift stood on when `speed` is 0.
        @discardableResult func climb(_ metres: Double, _ seconds: Double, speed: Double = 0) -> Rider {
            move(seconds, speed: speed, climbRate: metres / seconds)
        }

        @discardableResult func stand(_ seconds: Double) -> Rider { move(seconds, speed: 0, climbRate: 0) }

        @discardableResult func ride(_ seconds: Double) -> Rider { move(seconds, speed: 12, climbRate: 0) }

        private func move(_ seconds: Double, speed: Double, climbRate: Double) -> Rider {
            let until = t + seconds
            while t < until {
                t += 1 / Self.hz
                altitude += climbRate / Self.hz
                let sample = MotionSample(t: t, accelWithGravity: MotionSynth.acceleration(t, speed: speed, random: &random), rotationRate: Vec3(x: 0, y: 0, z: 0))
                pedometer.push(sample)
                stillness.push(sample)
                if t - lastReading >= Self.readingSec { read() }
            }
            return self
        }

        private func read() {
            let pressure = Self.seaLevelHPa - altitude * Tracker.hPaPerMetre + 0.02 * (2 * random.next() - 1)
            state = Tracker.update(state, guide, reading: StationReading(
                nowMs: t * 1000, steps: pedometer.stepsBetween(lastReading, t), stride: stride ?? pedometer.stride,
                still: stillness.isStill(), pressure: barometer ? pressure : nil
            ))
            lastReading = t
        }

        var step: String { guide.walk.steps[state.step].instruction }
        var view: StationProgressView { Tracker.view(state, guide, nowMs: t * 1000) }
    }

    private typealias S = StationProgressTests

    @Test func reachesTheStairsThePlatformAndTheTrainAsTheRiderDoes() {
        let rider = Rider(S.timesSq)
        #expect(rider.walk(55).step == "Follow signs for the 7")
        #expect(rider.walk(8).step == "Take the stairs down to the mezzanine")
        #expect(rider.climb(-5, 10, speed: 0.9).step == "Take the stairs down to the mezzanine")
        #expect(rider.walk(6).step == "Walk along the platform")
        #expect(rider.walk(30).step == "Walk along the platform")
        #expect(rider.walk(12).step == "Board the 7")
        #expect(!rider.stand(120).state.boarded)
        #expect(rider.ride(25).state.boarded)
    }

    @Test func findsThePlatformAtTheFootOfTheStairsWhenTheStrideUndercountsTheCorridor() {
        let rider = Rider(S.timesSq, stride: 0.5)
        rider.walk(62)
        #expect(rider.step == "Follow signs for the 7")
        #expect(rider.climb(-5, 10, speed: 0.9).walk(6).step == "Walk along the platform")
    }

    @Test func walksTheStairsByStrideWithoutABarometer() {
        let rider = Rider(S.timesSq, barometer: false)
        #expect(rider.walk(62).step == "Take the stairs down to the mezzanine")
        #expect(rider.climb(-5, 12, speed: 0.9).step == "Walk along the platform")
        #expect(rider.walk(42).step == "Board the 7")
    }

    @Test func saysHowFarIsLeftOnAStepItIsPacingOut() {
        let view = Rider(S.timesSq).walk(20).view
        #expect(view.confidence == .sensed)
        #expect(view.advancesInMs == nil)
        #expect(view.metresLeft! > 35)
        #expect(view.metresLeft! < 45)
    }

    @Test func holdsOnACorridorWhileTheRiderStandsInIt() {
        #expect(Rider(S.timesSq).walk(20).stand(120).step == "Follow signs for the 7")
    }

    @Test func ridesTheEscalatorUpWalksThePassageAndTakesTheStairsDownToThePlatform() {
        let rider = Rider(S.fulton)
        #expect(rider.climb(9, 40).step == "Take the escalator up")
        #expect(rider.stand(4).step == "Walk through the passage to the A C")
        #expect(rider.walk(100).step == "Walk through the passage to the A C")
        #expect(rider.walk(22).step == "Take the stairs down to the platform")
        #expect(rider.climb(-6, 12, speed: 0.9).walk(5).step == "Walk to the middle of the platform")
        #expect(rider.walk(28).step == "Board the A")
    }

    @Test func neverTakesAStandingEscalatorRideForATrain() {
        #expect(!Rider(S.fulton).climb(30, 90).state.boarded)
    }

    @Test func timesAStandingEscalatorRideWithoutABarometerAndSaysItIsGuessing() {
        let rider = Rider(S.fulton, barometer: false)
        rider.climb(9, 20)
        #expect(rider.view.confidence == .timed)
        #expect(rider.view.index == 0)
        #expect(rider.climb(9, 50).step == "Walk through the passage to the A C")
        #expect(rider.view.confidence == .sensed)
    }

    private static let plain = guide([step("walk", "Follow signs for the 7", 30, 30), step("stairs", "Take the stairs down", 10, 10, -1),
                                      step("board", "Board the 7", 0, 0)])

    private func read(_ state: StationProgress, _ nowMs: Double) -> StationProgress {
        Tracker.update(state, S.plain, reading: StationReading(nowMs: nowMs, steps: nil, stride: Pedometer.defaultStride, still: nil))
    }

    @Test func withoutSensorsMovesOnOnceAStepHasHadHalfAgainItsTimeHoldingAtTheLast() {
        let state = Tracker.start(S.plain, nowMs: 0)
        #expect(Tracker.view(state, S.plain, nowMs: 0).advancesInMs == 45_000)
        #expect(Tracker.view(state, S.plain, nowMs: 0).confidence == .timed)
        #expect(read(state, 44_000).step == 0)
        #expect(read(state, 45_000).step == 1)
        let held = read(state, 600_000)
        #expect(held.step == 2)
        #expect(Tracker.view(held, S.plain, nowMs: 600_000).advancesInMs == nil)
    }

    @Test func tightensTheSlackSoTheStepsAreDoneByTheDepartureNeverBelowTheExpectedPace() {
        let tight = S.guide(S.plain.walk.steps, departureMs: 50_000)
        #expect(Tracker.view(Tracker.start(tight, nowMs: 0), tight, nowMs: 0).advancesInMs == 30_000 * (50.0 / 40))
        let missed = S.guide(S.plain.walk.steps, departureMs: 10_000)
        #expect(Tracker.view(Tracker.start(missed, nowMs: 0), missed, nowMs: 0).advancesInMs == 30_000)
    }

    @Test func movesOnByHandAndFinishesAfterTheLastStep() {
        var state = Tracker.advance(Tracker.start(S.plain, nowMs: 0), S.plain, nowMs: 1000)!
        let view = Tracker.view(state, S.plain, nowMs: 1000)
        #expect(view.index == 1)
        #expect(view.total == 3)
        #expect(view.next?.instruction == "Board the 7")
        state = Tracker.advance(state, S.plain, nowMs: 2000)!
        #expect(Tracker.advance(state, S.plain, nowMs: 3000) == nil)
    }

    private let sensors = StationSensors(motionAt: 99, sensorStill: false, stride: 0.8, pressure: (99.5, 1012))

    @Test func sensedReadingPassesOnFreshStepsStillnessAndPressure() {
        #expect(Tracker.sensedReading(sensors, t: 100, nowMs: 5000, steps: { 3 }, defaultStride: Pedometer.defaultStride)
            == StationReading(nowMs: 5000, steps: 3, stride: 0.8, still: false, pressure: 1012))
    }

    @Test func sensedReadingDropsStaleMotionAndStalePressureEachOnItsOwn() {
        var quiet = sensors
        quiet.motionAt = 97.9
        let noMotion = Tracker.sensedReading(quiet, t: 100, nowMs: 5000, steps: { 3 }, defaultStride: Pedometer.defaultStride)
        #expect(noMotion.steps == nil)
        #expect(noMotion.still == nil)
        var oldPressure = sensors
        oldPressure.pressure = (97, 1012)
        let noPressure = Tracker.sensedReading(oldPressure, t: 100, nowMs: 5000, steps: { 3 }, defaultStride: Pedometer.defaultStride)
        #expect(noPressure.pressure == nil)
        #expect(noPressure.steps == 3)
    }

    @Test func sensedReadingFallsBackToTheDefaultStrideWithNoSensorsAtAll() {
        #expect(Tracker.sensedReading(nil, t: 100, nowMs: 5000, steps: { 3 }, defaultStride: Pedometer.defaultStride)
            == StationReading(nowMs: 5000, steps: nil, stride: Pedometer.defaultStride, still: nil, pressure: nil))
    }
}
