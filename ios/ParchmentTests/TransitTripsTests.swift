import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private let base = Date(timeIntervalSince1970: 1_793_779_200) // 2026-11-04T08:00:00Z
private func now(_ minutes: Double) -> Double { (base.timeIntervalSince1970 + minutes * 60) * 1000 }

/// A run leaving the door at `leave`, boarding 5 min later, arriving at `arrive` (minutes past base).
private func run(_ leave: Double, _ arrive: Double, live: Bool = true, slack: Double? = nil) -> TripAdvice.Run {
    TripAdvice.Run(leaveBy: now(leave), departAt: now(leave + 5), arriveAt: now(arrive), live: live, minTransferSlackSec: slack)
}

private func profile(_ runs: [TripAdvice.Run], planned: Int = 0, validUntil: Double = 90) -> TripAdvice.Profile {
    TripAdvice.Profile(runs: runs, plannedRunIndex: planned, validUntil: now(validUntil))
}

private func advice(_ p: TripAdvice.Profile, _ at: Double, _ options: TripAdvice.Options = .init()) -> TripAdvice.State? {
    TripAdvice.advice(p, now: now(at), options: options)?.state
}

/// `trip-advice.test.ts`.
struct TripAdviceTests {
    @Test func hurryInsideTheBufferWithTheNextRun() {
        let state = advice(profile([run(10, 40), run(20, 50)]), 9)
        #expect(state == .hurry(race: .init(departAtMs: now(15), walkMs: 300_000, spareMs: 60_000, bufferMs: 120_000, runFactor: nil),
                                next: .init(departAtMs: now(25), laterMin: 10)))
    }

    @Test func theBufferComesFromTheRider() {
        let p = profile([run(10, 40), run(20, 50)])
        #expect(advice(p, 6, .init(transitBufferMinutes: 5))?.kind == .hurry)
        #expect(advice(p, 6, .init(transitBufferMinutes: 2))?.kind == .leave)
    }

    @Test func leaveByAndItsLaterSameArrivalRun() {
        #expect(advice(profile([run(10, 40), run(25, 52)]), 6) == .leave(nextLaterMin: 12, race: .init(
            departAtMs: now(15), walkMs: 300_000, spareMs: 240_000, bufferMs: 120_000, runFactor: nil)))
        #expect(advice(profile([run(10, 40), run(20, 46)]), 0) == .by(leaveByMs: now(10), future: false))
        #expect(advice(profile([run(10, 40), run(14, 40.5), run(25, 55)]), 0) == .by(leaveByMs: now(14), future: false))
        #expect(advice(profile([run(10, 40), run(16, 46)]), 7) == .by(leaveByMs: now(10), future: false))
    }

    @Test func frequentServiceIsQuietOrSaysHowOften() {
        #expect(advice(profile([run(10, 40), run(13, 43)]), 9) == nil)
        #expect(advice(profile([run(10, 40), run(13, 43), run(16, 46), run(19, 49)]), 0) == .frequent(everyMin: 3))
        #expect(advice(profile([run(10, 40), run(13, 43), run(20, 46)]), 0) == nil)
    }

    @Test func missedLeftAndGone() {
        let p = profile([run(10, 40), run(24, 54, live: false)])
        let missed = TripAdvice.advice(p, now: now(11))
        #expect(missed?.state == .missed(departAtMs: now(29), left: false))
        #expect(missed?.live == false)
        #expect(advice(p, 16) == .missed(departAtMs: now(29), left: true))
        #expect(advice(profile([run(10, 40), run(14, 40), run(25, 55)]), 11)?.kind == .leave)
        #expect(advice(profile([run(10, 40), run(20, 50)]), 21) == .gone)
    }

    @Test func aFuturePlanNamesTheLeaveTimeAndTheBoardingReFindsTheRun() {
        #expect(advice(profile([run(70, 100), run(80, 110)]), 0, .init(future: true)) == .by(leaveByMs: now(70), future: true))
        #expect(advice(profile([run(10, 40), run(20, 60)]), 0, .init(boardsAtMs: now(25))) == nil)
        #expect(TripAdvice.isFuturePlan(ISODate.format(base.addingTimeInterval(21 * 60)), now: now(0)))
        #expect(!TripAdvice.isFuturePlan(ISODate.format(base.addingTimeInterval(19 * 60)), now: now(0)))
    }

    @Test func runWhenOnlyAJogMakesIt() {
        let p = profile([run(10, 40), run(25, 55)])
        #expect(advice(p, 12, .init(runFactor: 1.8))?.kind == .run)
        #expect(advice(p, 12)?.kind == .missed)
    }

    @Test func tightTransferAndSameArrival() {
        #expect(TripAdvice.advice(profile([run(10, 40, slack: 90), run(20, 50)]), now: now(0))?.tight == .init(minutes: 2))
        #expect(TripAdvice.sameArrivalDepartAt(profile([run(10, 40), run(14, 40.5), run(25, 55)]), departMs: now(15)) == now(19))
    }

    @Test func statusLinesForThePageAndTheCard() {
        let hurry = TripAdvice.advice(profile([run(10, 40), run(20, 50)]), now: now(9))!
        let header = TripAdviceStatus.status(hurry, now: now(9), surface: .header)
        #expect(header?.word == "Hurry")
        #expect(header?.details == ["1 min to spare", "next 10 min later"])
        #expect(header?.tone == .hurry)
        let by = TripAdvice.advice(profile([run(10, 40), run(20, 46)]), now: now(0))!
        #expect(TripAdviceStatus.status(by, now: now(0), surface: .card)?.word == "Leave in 10 min")
        let missed = TripAdvice.advice(profile([run(10, 40), run(24, 54)]), now: now(16))!
        #expect(TripAdviceStatus.status(missed, now: now(16), surface: .card)?.details == ["finding a later one"])
        #expect(TripAdviceStatus.reach(missed.state) == .departed)
    }

    @Test func tightChangesKeyedByTheRideBoarded() {
        let d = { (m: Double) in base.addingTimeInterval(m * 60) }
        let segments = [
            TripAdvice.ChangeSegment(mode: "transit", startTime: d(0), endTime: d(10), duration: 600),
            TripAdvice.ChangeSegment(mode: "walking", startTime: d(10), endTime: d(14), duration: 240, waitSeconds: 60),
            TripAdvice.ChangeSegment(mode: "transit", startTime: d(14), endTime: d(30), duration: 960, stopName: "Atlantic Av"),
        ]
        #expect(TripAdvice.tightChanges(segments) == [2: .init(minutes: 1, stop: "Atlantic Av")])
    }
}

/// `transit-reachability.test.ts`.
struct TransitReachabilityTests {
    @Test func readsEveryState() {
        #expect(TransitReachability.departure(now(-1), now: now(0), remainingWalkSec: 0) == .departed)
        #expect(TransitReachability.departure(now(3), now: now(0), remainingWalkSec: 300) == .unreachable)
        #expect(TransitReachability.departure(now(3), now: now(0), remainingWalkSec: 300, runFactor: 1.8) == .run)
        #expect(TransitReachability.departure(now(6), now: now(0), remainingWalkSec: 300, graceSec: 120) == .hurry)
        #expect(TransitReachability.departure(now(9), now: now(0), remainingWalkSec: 300, graceSec: 120) == .ok)
    }

    @Test func theWalkBurnsDownFromTheFixElseThePlan() {
        let stop = Coordinates(lat: 40.0, lng: -74.0)
        let walk = TransitReachability.AccessWalk(plannedSec: 600, arrivalMs: now(10), distanceM: 810, stop: stop,
                                                  position: Coordinates(lat: 40.001, lng: -74.0), accuracyM: 20)
        #expect(abs(TransitReachability.remainingAccessWalkSec(walk, now: now(0)) - 111.2 * 1.3 / 1.35) < 1)
        var coarse = walk
        coarse.accuracyM = 500
        #expect(TransitReachability.remainingAccessWalkSec(coarse, now: now(4)) == 360)
        #expect(!TransitReachability.seemsAboard(nil, stop: stop, start: nil))
        #expect(TransitReachability.seemsAboard(Coordinates(lat: 40.01, lng: -74.0), stop: stop, start: nil))
    }
}

/// `departure-board.test.ts`, `run-tracking.test.ts` and `depCountdown`.
struct DepartureBoardTests {
    private let leg: DepartureBoard.Leg = {
        var segment = TimelineSegment(id: "s", legIndex: 0, mode: "transit", vehicleType: "bus", startTime: base, endTime: base, duration: 0, distance: 0)
        segment.lineName = "7"
        segment.lineColor = "123456"
        segment.headsign = "Uptown"
        segment.transitDetails = .object(["directionId": .string("0"),
                                          "departureStop": .object(["location": .object(["lat": .number(35), "lng": .number(-80)])])])
        return DepartureBoard.Leg(segment)
    }()

    private func row(_ minutes: Double, line: String = "7", direction: String = "0", live: Bool = false, cancelled: Bool = false,
                     trip: String? = nil) -> NearbyDeparture {
        NearbyDeparture(tripId: trip, shortName: line, directionId: direction, departureTime: ISODate.format(base.addingTimeInterval(minutes * 60)),
                        realTime: live, cancelled: cancelled)
    }

    @Test func keepsTheLegsLineAndDirectionOneRunPerMinute() {
        let pool = DepartureBoard.pool([row(1), row(1, live: true, cancelled: true), row(5, direction: "1"), row(9, line: "8"), row(12)], leg: leg)
        let runs = DepartureBoard.runs(pool, leg: leg, from: now(0))
        #expect(runs.map(\.ms) == [now(1), now(12)])
        #expect(runs[0].realTime)
        #expect(!runs[0].cancelled)
        #expect(runs[0].route?.color == "123456")
    }

    @Test func windowsPastAndUpcomingRuns() {
        let runs = (0..<30).map { DepartureBoard.Option(ms: now(Double($0 * 5 - 60)), realTime: false) }
        let window = DepartureBoard.window(runs, now: now(0), planned: now(70))
        #expect(window.first?.ms == now(-40))
        #expect(window.last?.ms == now(75))
        #expect(DepartureBoard.window(runs, now: now(0), planned: now(0)).count == 8 + 12)
    }

    @Test func untrackedRunsBeforeATrackedOneMayNotRun() {
        let a = DepartureBoard.Option(ms: now(1), realTime: false, route: .init(shortName: "7"))
        let b = DepartureBoard.Option(ms: now(5), realTime: true, route: .init(shortName: "7"))
        #expect(DepartureBoard.mayNotRun(a, in: [a, b]))
        #expect(!DepartureBoard.mayNotRun(b, in: [a, b]))
        let otherLine = DepartureBoard.Option(ms: now(5), realTime: true, route: .init(shortName: "8"))
        #expect(DepartureBoard.mayNotRun(a, in: [a, otherLine]) == false)
    }

    @Test func countdownWords() {
        #expect(DepartureBoard.countdown(now(-3), now: now(0)).lead == "3m ago")
        #expect(DepartureBoard.countdown(now(-61), now: now(0)).lead == "departed")
        #expect(DepartureBoard.countdown(now(0.2), now: now(0)) == ("now", true))
        #expect(DepartureBoard.countdown(now(4), now: now(0)).lead == "4 min")
        #expect(DepartureBoard.countdown(now(65), now: now(0)).lead == "1h 5m")
    }

    @Test func aLateRunShowsItsTimetableAndARunAlertFindsItsChip() {
        var run = DepartureBoard.Option(ms: now(14), realTime: true, delaySec: 240, scheduledMs: now(10))
        let card = DepartureBoard.card(run, leg: leg, planned: false, state: .ok, now: now(0), alert: nil, doubtful: false)
        #expect(card.scheduled != nil)
        #expect(card.title.hasSuffix("4 min late"))
        run.cancelled = true
        #expect(DepartureBoard.card(run, leg: leg, planned: false, state: .ok, now: now(0), alert: nil, doubtful: true).mayNotRun == false)
        let alert = ServiceAlert(id: "a", informedEntities: [.init(tripId: "T9")])
        #expect(DepartureBoard.runAlert([alert], tripId: "mta_T9")?.id == "a")
    }
}

/// `trip-rebooking.test.ts`.
struct TripRebookingTests {
    private func segment(_ mode: String, _ start: Double, _ end: Double, wait: Double? = nil) -> TimelineSegment {
        TimelineSegment(id: "\(mode)\(start)", legIndex: 0, mode: mode, vehicleType: mode, startTime: base.addingTimeInterval(start * 60),
                        endTime: base.addingTimeInterval(end * 60), duration: (end - start) * 60, distance: 0, waitSeconds: wait)
    }

    private func trip(_ segments: [TimelineSegment]) -> TripOption {
        TripOption(id: "t", mode: "transit", vehicleType: "bus", totalDuration: 0, totalDistance: 0, segments: segments,
                   startTime: segments[0].startTime, endTime: segments.last!.endTime, isRecommended: true, rank: 1)
    }

    private func minutes(_ date: Date) -> Double { date.timeIntervalSince(base) / 60 }

    @Test func aLaterFirstBoardingShiftsTheApproachAndRollsLaterRides() async {
        let original = trip([segment("walking", 0, 5), segment("transit", 5, 15), segment("walking", 15, 18, wait: 60), segment("transit", 18, 30)])
        let moved = await TripRebooking.change(original, segment: 1, to: now(15)) { _, min in min <= now(28) ? now(28) : nil }
        #expect(moved?.segments.map { minutes($0.startTime) } == [10, 15, 25, 28])
        #expect(moved.map { minutes($0.endTime) } == 40)
        #expect(abs((moved?.totalDuration ?? 0) - 1800) < 0.01)
        #expect(original.segments[1].startTime == base.addingTimeInterval(300))
    }

    @Test func midTripTheWaitAbsorbsTheChangeAndCannotGoBelowZero() async {
        let original = trip([segment("transit", 0, 10), segment("walking", 10, 16, wait: 120), segment("transit", 16, 30)])
        let later = await TripRebooking.change(original, segment: 2, to: now(20)) { _, _ in nil }
        #expect(later?.segments[1].waitSeconds == 360)
        #expect(later.map { minutes($0.segments[0].startTime) } == 0)
        #expect(await TripRebooking.change(original, segment: 2, to: now(13)) { _, _ in nil } == nil)
        #expect(await TripRebooking.change(original, segment: 2, to: now(16) + 500) { _, _ in nil } == nil)
    }

    @Test func callsMoveWithTheirRide() {
        var ride = segment("transit", 5, 15)
        ride.transitDetails = .object(["departureStop": .object(["departureTime": .string(ISODate.format(base.addingTimeInterval(300)))])])
        ride.shift(by: 600_000)
        #expect(ride.transitDetails?["departureStop"]?["departureTime"]?.stringValue == ISODate.format(base.addingTimeInterval(900)))
        #expect(ride.raw["startTime"]?.stringValue == ISODate.format(base.addingTimeInterval(900)))
    }
}

/// `station-walks.test.ts`, `transfer.test.ts` and `boarding.test.ts`.
struct StationGuidanceTests {
    private func walk(_ json: String) -> StationGuidance.Walk { try! JSONDecoder().decode(StationGuidance.Walk.self, from: Data(json.utf8)) }

    @Test func transfersOnlyBetweenStationRides() {
        let transfer = StationGuidance.Transfer(class: "in_station", surfaces: false, reentryFree: nil, seconds: 150, source: "graph", walk: nil)
        let rides = [StationGuidance.Segment(mode: "transit", routeType: "subway"), .init(mode: "walking"),
                     .init(mode: "transit", routeType: "subway", transfer: transfer)]
        #expect(StationGuidance.transfer(rides, at: 1) == transfer)
        #expect(StationGuidance.transfer(rides, at: 2) == nil)
        let bus = [StationGuidance.Segment(mode: "transit", routeType: "bus"), .init(mode: "transit", routeType: "subway", transfer: transfer)]
        #expect(StationGuidance.transfer(bus, at: 1) == nil)
        #expect(StationGuidance.transferParts(transfer).kind == "In-station")
        #expect(StationGuidance.transferParts(transfer).parts == ["2 min 30 s"])
        let out = StationGuidance.Transfer(class: "out_of_system", surfaces: true, reentryFree: false, seconds: 300, source: "estimated", walk: nil)
        #expect(StationGuidance.transferParts(out).parts == ["≈ 5 min", "via street", "pay again to re-enter"])
        #expect(!StationGuidance.isEstimate(transfer))
        #expect(StationGuidance.isEstimate(out))
    }

    @Test func walksSplitByLevelAndStreetWalksTheyReplace() {
        let inside = walk(#"{"estimate":false,"seconds":90,"geometry":{"coordinates":[[0,0],[0,1],[0,2],[0,3]]},"vertexLevels":[0,0,-1,-1],"steps":[]}"#)
        #expect(StationGuidance.levelRuns(inside).map(\.coordinates.count) == [3, 2])
        let transfer = StationGuidance.Transfer(class: "in_station", surfaces: false, reentryFree: nil, seconds: 90, source: "graph", walk: inside)
        let rides = [StationGuidance.Segment(mode: "transit", routeType: "subway"), .init(mode: "walking"),
                     .init(mode: "transit", routeType: "subway", transfer: transfer)]
        #expect(StationGuidance.replacedTransferWalks(rides) == [1])
        #expect(StationGuidance.walks(rides, at: 1).map(\.kind) == [.transfer])
    }

    @Test func boardingHintAndPlatformWalk() {
        let position = StationGuidance.BoardingPosition(section: "front", fraction: 0.9, savesSeconds: 45, toward: "transfer", landmark: "the 7 · Flushing")
        #expect(StationGuidance.car(position) == 4)
        #expect(StationGuidance.boardingText(position) == ("Board near the front", "for the 7"))
        let steps = [StationGuidance.Step(type: "stairs", instruction: "Down the stairs", duration: 20),
                     StationGuidance.Step(type: "platform", instruction: "Walk along the platform", duration: 30),
                     StationGuidance.Step(type: "board", instruction: "Board", duration: 0)]
        #expect(StationGuidance.stepText(steps, 1, spot: "front") == "Walk to the front of the platform")
        #expect(StationGuidance.levelChangeText(-2) == "Down 2 levels")
        #expect(StationGuidance.entrancePhrase(.init(role: "exit", name: "Canal St")) == "Exit at Canal St")
    }
}

/// The web's race-zone cases in `trip-advice.test.ts`.
struct RaceZoneTests {
    private let min = 60_000.0

    @Test func marksWhereAlongTheWalkEachPieceOfAdviceBegins() {
        let race = TripAdvice.Race(departAtMs: 0, walkMs: 0, spareMs: 0, bufferMs: 2 * min, runFactor: 1.5)
        let zones = TripAdvice.raceZones(race, leadMs: 10 * min)
        #expect(zones.map(\.kind) == [.calm, .leave, .hurry, .run, .tooFar])
        #expect(zones.map { $0.fromMs / min } == [0, 5, 8, 10, 15])
        var noRun = race
        noRun.runFactor = nil
        #expect(TripAdvice.raceZones(noRun, leadMs: min).map(\.kind) == [.hurry, .tooFar])
    }

    @Test func theApproachRaceCountsTheWalkLeftAgainstTheDeparture() {
        let race = TripAdvice.approachRace(departAtMs: 10 * min, nowMs: 0, toStopSec: 420, runFactor: 1.5)
        #expect(race == TripAdvice.Race(departAtMs: 10 * min, walkMs: 7 * min, spareMs: 3 * min, bufferMs: 2 * min, runFactor: 1.5))
        #expect(TripAdvice.approachRace(departAtMs: 5 * min, nowMs: 0, toStopSec: 480, runFactor: nil).spareMs == -3 * min)
    }

    @Test func spareZonesRunFromLateToEarly() {
        let zones = TripAdvice.spareZones(TripAdvice.approachRace(departAtMs: 10 * min, nowMs: 0, toStopSec: 0, runFactor: 1.5), nowMs: 0)
        #expect(zones.map(\.kind) == [.tooFar, .run, .hurry, .leave, .calm])
        #expect(zones.map { $0.toMs / min } == [-5, 0, 2, 5, 10])
    }

    @Test func theArrivalZoneIsEarlyWithOverFiveMinutesSpare() {
        let zone = { (dep: Double, sec: Double, run: Double?) in
            TripAdvice.arrivalZone(TripAdvice.approachRace(departAtMs: dep * self.min, nowMs: 0, toStopSec: sec, runFactor: run), nowMs: 0)
        }
        #expect(zone(12, 180, nil) == .calm)
        #expect(zone(8, 300, nil) == .leave)
        #expect(zone(8, 420, nil) == .hurry)
        #expect(zone(8, 600, 1.5) == .run)
    }
}
