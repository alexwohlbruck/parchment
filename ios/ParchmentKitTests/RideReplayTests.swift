import Foundation
import Testing
@testable import ParchmentKit

/// Subway rides underground, replayed through the estimator from traces in the recorder's format (Android's
/// RideReplayTest has the same cases).

/// When a train actually reaches a stop and leaves it; leaving on arrival runs straight through.
private struct Visit {
    var arrive: Double
    var depart: Double
}

/// The train standing between stations, as at a signal.
private struct Hold {
    var from: Double
    var to: Double
}

private struct TrainAt {
    var s: Double
    var still: Bool
}

/// A ride as it really went: where the train was at each moment, and whether it stood still.
private struct SyntheticRide {
    var stops: [RideStop]
    var visits: [Visit]
    var holds: [Hold] = []

    func at(_ t: Double) -> TrainAt {
        if t <= visits[0].depart { return TrainAt(s: stops[0].s, still: true) }
        for k in 0..<(visits.count - 1) {
            if t <= visits[k].depart { return TrainAt(s: stops[k].s, still: visits[k].depart > visits[k].arrive) }
            let next = visits[k + 1]
            if t >= next.arrive { continue }
            let inRun = holds.filter { $0.from >= visits[k].depart && $0.to <= next.arrive }
            return TrainAt(s: s(k, inRun, t), still: inRun.contains { t >= $0.from && t < $0.to })
        }
        return TrainAt(s: stops[stops.count - 1].s, still: true)
    }

    private func s(_ k: Int, _ holds: [Hold], _ t: Double) -> Double {
        let held = holds.reduce(0) { $0 + max(0, min(t, $1.to) - $1.from) }
        let moving = visits[k + 1].arrive - visits[k].depart - holds.reduce(0) { $0 + $1.to - $1.from }
        return stops[k].s + (t - visits[k].depart - held) / moving * (stops[k + 1].s - stops[k].s)
    }

    /// A trace as the app would record this ride: motion at 25 Hz unless `motion` is off, a tick each second with the
    /// fix, feed report and predicted calls given, written by the recorder and read back.
    func trace(from: Double, to: Double, realtime: Bool = false, motion: Bool = true,
               fix: (Double, TrainAt) -> RideFix? = { _, _ in nil }, report: (Double) -> RideVehicleStop? = { _ in nil },
               calls: (Double) -> [String: Double]? = { _ in nil }, known: Set<String> = []) -> RideTrace {
        var lines: [String] = []
        let recorder = RideTraceRecorder(write: { lines.append($0) })
        recorder.begin(stops, start: (at(from).s, from), realtime: realtime)
        var random = SeededRandom(seed: 7)
        var sampleT = from
        var t = from
        while t <= to {
            while motion && sampleT <= t {
                let speed = at(sampleT).still ? 0.0 : 10.0
                recorder.motion(MotionSample(t: sampleT / 1000, accelWithGravity: MotionSynth.acceleration(sampleT / 1000, speed: speed, random: &random),
                                             rotationRate: Vec3(x: 0, y: 0, z: 0)))
                sampleT += 1000 / 25
            }
            let predicted = calls(t)
            recorder.tick(RideTick(observation: RideObservation(now: t, fix: fix(t, at(t)), vehicleStop: report(t)), calls: predicted,
                                   known: predicted == nil ? [] : known))
            t += 1000
        }
        return RideTrace.decode(lines)!
    }
}

struct RideReplayTests {
    private let t0 = 1_800_000_000_000.0
    private let hop = 120_000.0
    private let dwell = 30_000.0
    private let sec = 1000.0
    private let keys = (0...5).map { "s\($0)" }
    private var from: Double { t0 + 10_000 }

    private func arrive(_ k: Int) -> Double { k == 0 ? t0 : t0 + Double(k) * (hop + dwell) - dwell }
    private func depart(_ k: Int) -> Double { k == 0 ? t0 : arrive(k) + dwell }

    private var stops: [RideStop] {
        keys.enumerated().map { k, key in
            RideStop(key: key, name: key, s: 300 + 600 * Double(k), timeMs: arrive(k), departureMs: k < 5 ? depart(k) : nil)
        }
    }

    private func visits(_ shift: (Int) -> Double = { _ in 0 }) -> [Visit] {
        (0...5).map { Visit(arrive: arrive($0) + shift($0), depart: depart($0) + shift($0)) }
    }

    private func replay(_ trace: RideTrace) -> [(t: Double, e: RideEstimate)] {
        trace.replay().enumerated().map { (from + Double($0.offset) * sec, $0.element) }
    }

    private func shown(_ run: [(t: Double, e: RideEstimate)], _ k: Int) -> Double? {
        run.first { $0.e.shownS >= stops[k].s }?.t
    }

    private func estimate(_ run: [(t: Double, e: RideEstimate)], at t: Double) -> RideEstimate {
        run.first { $0.t >= t }!.e
    }

    private func expectReached(_ run: [(t: Double, e: RideEstimate)], _ k: Int, _ actual: Double) {
        let at = shown(run, k)
        #expect(at.map { $0 >= actual && $0 <= actual + RideEstimator.dwellMinMs + 3 * sec } == true,
                "stop \(k) shown \(at.map { ($0 - actual) / 1000 } ?? .nan) s from its arrival")
    }

    @Test func stationStopsUndergroundLandOnEachStationAsTheTrainPullsIn() {
        let run = replay(SyntheticRide(stops: stops, visits: visits()).trace(from: from, to: arrive(5) + 30 * sec))
        for k in 1...4 { expectReached(run, k, arrive(k)) }
        let arrived = run.first { $0.e.arrived }?.t
        #expect(arrived.map { $0 >= arrive(5) && $0 <= arrive(5) + RideEstimator.dwellMinMs + 3 * sec } == true)
    }

    @Test func aSignalHoldEarlyInTheRunIsNotTakenForTheNextStation() {
        let holdAt = depart(2) + 0.3 * hop
        let held = 25 * sec
        let ride = SyntheticRide(stops: stops, visits: visits { $0 >= 3 ? held : 0 }, holds: [Hold(from: holdAt, to: holdAt + held)])
        let run = replay(ride.trace(from: from, to: arrive(5) + held + 30 * sec))
        expectReached(run, 3, arrive(3) + held)
        expectReached(run, 4, arrive(4) + held)
    }

    @Test func anExpressHeldAtAStationItRunsThroughCountsNeitherItNorTheNextStopAndKeepsItsArrival() {
        let actual = [Visit(arrive: t0, depart: t0), Visit(arrive: arrive(1), depart: depart(1)), Visit(arrive: t0 + 210 * sec, depart: t0 + 230 * sec),
                      Visit(arrive: t0 + 360 * sec, depart: t0 + 390 * sec), Visit(arrive: t0 + 510 * sec, depart: t0 + 540 * sec),
                      Visit(arrive: t0 + 660 * sec, depart: t0 + 660 * sec)]
        let predicted = ["s1": arrive(1), "s3": t0 + 340 * sec, "s4": t0 + 490 * sec, "s5": t0 + 640 * sec]
        let ride = SyntheticRide(stops: stops, visits: actual)
        let run = replay(ride.trace(from: from, to: t0 + 700 * sec, realtime: true, calls: { _ in predicted }, known: Set(keys.dropFirst())))
        #expect(estimate(run, at: t0 + 255 * sec).s > stops[2].s)
        expectReached(run, 3, actual[3].arrive)
        expectReached(run, 4, actual[4].arrive)
        #expect(abs(estimate(run, at: t0 + 300 * sec).arrivalMs! - actual[5].arrive) <= 30 * sec)
    }

    @Test func aLateTrainsPredictedDelayReachesTheArrivalTimeWhileAboardAndTheStopsFollowIt() {
        let late = 180 * sec
        var actual = visits { $0 >= 2 ? late : 0 }
        actual[1] = Visit(arrive: arrive(1), depart: depart(1) + late)
        var predicted: [String: Double] = [:]
        for k in 1...5 { predicted[keys[k]] = arrive(k) + (k >= 2 ? late : 0) }
        let ride = SyntheticRide(stops: stops, visits: actual)
        let run = replay(ride.trace(from: from, to: actual[5].arrive + 30 * sec, realtime: true,
                                    calls: { $0 >= t0 + 60 * sec ? predicted : nil }, known: Set(keys)))
        #expect(abs(estimate(run, at: t0 + 30 * sec).arrivalMs! - arrive(5)) <= 5 * sec)
        #expect(abs(estimate(run, at: t0 + 100 * sec).arrivalMs! - actual[5].arrive) <= 30 * sec)
        for k in 2...4 { expectReached(run, k, actual[k].arrive) }
    }

    @Test func surfacingAtAnOutdoorStationTakesTheFixOverATimetableThatRanAhead() {
        let held = 120 * sec
        var actual = visits { $0 >= 3 ? held : 0 }
        actual[2] = Visit(arrive: arrive(2), depart: depart(2) + held)
        let outdoors = actual[4].arrive
        let ride = SyntheticRide(stops: stops, visits: actual)
        let run = replay(ride.trace(from: from, to: actual[5].arrive, motion: false,
                                    fix: { t, train in t >= outdoors ? RideFix(t: t, s: train.s, accuracy: 8, offset: 2) : nil }))
        let below = estimate(run, at: outdoors - sec)
        #expect(!below.fresh)
        #expect(below.s - ride.at(outdoors - sec).s > 300)
        let surfaced = estimate(run, at: outdoors)
        #expect(surfaced.fresh)
        #expect(abs(surfaced.s - stops[4].s) <= 1)
        #expect(abs(surfaced.shownS - stops[4].s) <= 1)
        #expect(abs(surfaced.arrivalMs! - actual[5].arrive) <= 35 * sec)
    }

    /// What the feed says every 15 s, from where the train really is.
    private func feed(_ ride: SyntheticRide) -> (Double) -> RideVehicleStop? {
        let stops = stops, keys = keys, t0 = t0, sec = sec
        return { t in
            guard (t - t0).truncatingRemainder(dividingBy: 15 * sec) == 0 else { return nil }
            let train = ride.at(t)
            if train.still, let at = stops.firstIndex(where: { abs($0.s - train.s) < 1 }) {
                return RideVehicleStop(t: t, stop: keys[at], status: .stoppedAt)
            }
            return RideVehicleStop(t: t, stop: keys[stops.firstIndex { $0.s > train.s }!], status: .inTransitTo)
        }
    }

    @Test func aHoldLateInTheRunPassesForAStationOnSensingAloneAndTheFeedsInTransitReportUndoesIt() {
        let holdAt = depart(2) + 0.8 * hop
        let held = 25 * sec
        let ride = SyntheticRide(stops: stops, visits: visits { $0 >= 3 ? held : 0 }, holds: [Hold(from: holdAt, to: holdAt + held)])
        let end = arrive(5) + held + 30 * sec
        #expect(shown(replay(ride.trace(from: from, to: end)), 3)! < arrive(3) + held)
        expectReached(replay(ride.trace(from: from, to: end, report: feed(ride))), 3, arrive(3) + held)
    }

    @Test func withoutSensorsTheFeedsStoppedAtReportsPlaceTheTrainAndConfirmTheLastStop() {
        let late = 90 * sec
        var actual = visits { $0 >= 3 ? late : 0 }
        actual[2] = Visit(arrive: arrive(2), depart: depart(2) + late)
        let ride = SyntheticRide(stops: stops, visits: actual)
        let run = replay(ride.trace(from: from, to: actual[5].arrive + 30 * sec, motion: false, report: feed(ride)))
        #expect(abs(shown(run, 3)! - actual[3].arrive) <= 20 * sec)
        #expect(!run.contains { $0.t < actual[5].arrive && $0.e.arrived })
        #expect(run.last!.e.arrived)
    }

    @Test func readsATraceAndroidWrote() {
        let lines = [
            #"{"type":"ride","realtime":true,"start":{"s":300.0,"t":1000.0},"stops":[{"key":"a","name":"A","s":300.0,"time":1000.0,"departure":1000.0},{"key":"b","name":"B","s":900.0,"time":121000.0}]}"#,
            #"{"type":"motion","t":1.0,"a":[0.0,0.0,9.81],"r":[0.0,0.0,0.0]}"#,
            #"{"type":"tick","now":2000.0,"stop":{"t":1500.0,"stop":"b","status":"InTransitTo"},"calls":{"b":150000.0},"known":["b"]}"#,
        ]
        let trace = RideTrace.decode(lines)
        #expect(trace?.stops.map(\.key) == ["a", "b"])
        #expect(trace?.realtime == true)
        guard case .tick(let tick) = trace?.events.last else { Issue.record("no tick"); return }
        #expect(tick.observation.vehicleStop == RideVehicleStop(t: 1500, stop: "b", status: .inTransitTo))
        #expect(tick.calls == ["b": 150_000])
    }
}
