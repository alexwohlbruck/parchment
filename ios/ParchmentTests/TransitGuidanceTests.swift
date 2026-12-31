import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's transit-progress, transit-stage-text, transit-announcement, aboard, alight-watch, after-ride, line-sequence,
/// station-guide, vehicle-approach and vehicle-switch tests.
private typealias F = GuidanceFixtures

private func close(_ a: Double, _ b: Double, _ tolerance: Double) -> Bool { abs(a - b) <= tolerance }
private func ms(_ iso: String) -> Double { (ISODate.parse(iso)!.timeIntervalSince1970 * 1000).rounded() }

private func route(_ segments: [(mode: String, geometry: [Coordinates])]) -> NavRoute {
    NavRoute(segments.map { NavSegmentInput(mode: $0.mode, geometry: $0.geometry) })
}

private func puck(_ route: NavRoute, _ s: Double, speed: Double = 1.4, snapped: Bool = true) -> PuckState {
    PuckState(position: route.point(at: s), bearing: 0, s: s, speed: speed, snapped: snapped, stepIndex: route.stepIndex(at: s), estimated: false)
}

extension TransitStage {
    var kind: String {
        switch self {
        case .toStop: "to-stop"
        case .wait: "wait"
        case .missedVehicle: "missed-vehicle"
        case .riding: "riding"
        case .missedStop: "missed-stop"
        }
    }
}

struct TransitProgressTests {
    private let walk = F.polyline([(0, 300)])
    private var ride: [Coordinates] { F.polyline([(90, 2000)], from: walk.last!) }
    private var walkOff: [Coordinates] { F.polyline([(0, 200)], from: ride.last!) }
    private var nav: NavRoute { route([("walking", walk), ("transit", ride), ("walking", walkOff)]) }
    private let departure = ms("2026-10-25T12:10:00Z")

    private var segments: [TransitSegmentInput] {
        let route = nav
        return [
            TransitSegmentInput(mode: "walking"),
            TransitSegmentInput(
                mode: "transit", startMs: departure, lineName: "16",
                departureStop: TransitStopInput(name: "Tryon", location: ride[0]),
                arrivalStop: TransitStopInput(name: "Carson", location: ride.last, arrivalMs: ms("2026-10-25T12:18:00Z")),
                intermediateStops: [TransitStopInput(name: "Stonewall", location: route.point(at: 800)),
                                    TransitStopInput(name: "Morehead", location: route.point(at: 1500))]
            ),
            TransitSegmentInput(mode: "walking"),
        ]
    }

    private func rides(_ route: NavRoute) -> [[RideStop]?] {
        segments.enumerated().map { i, segment in segment.mode == "transit" ? TransitProgress.rideStops(route, segmentIndex: i, segment: segment) : nil }
    }

    private func stage(_ s: Double, _ speed: Double = 1.4, now: Double? = nil, snapped: Bool = true) -> TransitStage? {
        let route = nav
        return TransitProgress.stage(route, segments: segments, rides: rides(route), puck: puck(route, s, speed: speed, snapped: snapped),
                                     nowMs: now ?? departure - 300_000)
    }

    @Test func placesEveryStopOnTheRideInOrder() {
        let stops = rides(nav)[1]!
        #expect(stops.map(\.name) == ["Tryon", "Stonewall", "Morehead", "Carson"])
        #expect(stops.map { Int($0.s.rounded()) } == [300, 800, 1500, 2300])
    }

    @Test func walksToTheStopThenWaitsAtIt() {
        #expect(stage(100) == .toStop(TransitBoarding(segmentIndex: 1, stop: "Tryon", departureMs: departure)))
        #expect(stage(280, 0)?.kind == "wait")
        #expect(stage(305, 0)?.kind == "wait")
    }

    @Test func standingAlongThePlatformIsStillWaiting() {
        #expect(stage(400, 0)?.kind == "wait")
        #expect(stage(500, 0.8)?.kind == "wait")
        #expect(stage(400, 9)?.kind == "riding")
        #expect(stage(600, 0)?.kind == "riding")
    }

    @Test func stillAtTheStopWellAfterDepartureMeansTheVehicleWasMissed() {
        #expect(stage(300, 0, now: departure + TransitProgress.missedGraceMs + 1000)?.kind == "missed-vehicle")
        #expect(stage(300, 0, now: departure + 30_000)?.kind == "wait")
    }

    @Test func countsDownTheStopsWhileRiding() {
        let early = stage(500, 10)?.ride
        #expect(early?.stopsLeft == 3)
        #expect(early?.nextStop == "Stonewall")
        #expect(early?.alight == "Carson")
        let late = stage(1600, 10)?.ride
        #expect(late?.stopsLeft == 1)
        #expect(late?.nextStop == "Carson")
    }

    @Test func announcesGetOffNextThenNow() {
        #expect(TransitProgress.event(stage(500, 10)!) == nil)
        #expect(TransitProgress.event(stage(1600, 10)!) == .alightNext)
        #expect(TransitProgress.event(stage(2200, 8)!) == .alightNow)
    }

    @Test func carryingOnOffTheRouteAtVehicleSpeedPastTheStopIsAMissedStop() {
        #expect(stage(2450, 1.4, now: departure, snapped: false) == nil)
        #expect(stage(2450, 9) == nil)
        #expect(stage(2450, 9, now: departure, snapped: false) == .missedStop(segmentIndex: 1, alight: "Carson"))
    }

    @Test func offTheLineAtWalkingPaceByTheAlightingStopIsGettingOff() {
        #expect(stage(2200, 1.2, now: departure, snapped: false)?.ride?.alighting == true)
        #expect(stage(2200, 9, now: departure, snapped: false)?.kind == "missed-stop")
        #expect(stage(1600, 1.2, now: departure, snapped: false)?.kind == "missed-stop")
    }

    @Test func arrivingAtTheStopOnABikeIsNotBoarding() {
        #expect(stage(295, 5.5)?.kind == "wait")
    }

    @Test func cyclingOnFromTheStopIsNotAMissedStop() {
        let bikeOff = route([("walking", walk), ("transit", ride), ("cycling", walkOff)])
        #expect(TransitProgress.stage(bikeOff, segments: segments, rides: rides(nav), puck: puck(bikeOff, 2450, speed: 6, snapped: false),
                                      nowMs: departure) == nil)
    }

    @Test func leavingTheLineNearTheEndOfTheRideIsAMissedStop() {
        #expect(stage(2000, 9, now: departure, snapped: false)?.kind == "missed-stop")
    }

    private var bikeRoute: NavRoute {
        let bike = F.polyline([(0, 900)])
        return NavRoute([
            NavSegmentInput(mode: "cycling", geometry: bike, duration: 200),
            NavSegmentInput(mode: "walking", geometry: F.polyline([(0, 100)], from: bike.last!), duration: 200, waitSeconds: 120),
            NavSegmentInput(mode: "transit", geometry: ride),
        ])
    }

    @Test func timesEachSegmentAtItsOwnPlannedPaceWaitsLeftOut() {
        let toStop = TransitStage.toStop(TransitBoarding(segmentIndex: 2, stop: "Tryon", departureMs: departure))
        #expect(close(TransitProgress.secondsToStop(bikeRoute, stage: toStop, s: 0), 280, 0.5))
        #expect(close(TransitProgress.secondsToStop(bikeRoute, stage: toStop, s: 450), 180, 0.5))
    }

    @Test func fallsBackToAPaceForTheModeWhenThePlanHasNoTime() {
        let untimed = route([("cycling", F.polyline([(0, 900)])), ("transit", ride)])
        let toStop = TransitStage.toStop(TransitBoarding(segmentIndex: 1, stop: "Tryon", departureMs: departure))
        #expect(close(TransitProgress.secondsToStop(untimed, stage: toStop, s: 0), 200, 0.5))
    }

    @Test func runningIsAnOptionOnlyOnFoot() {
        #expect(TransitProgress.walksToStop(bikeRoute, segmentIndex: 2))
        #expect(!TransitProgress.walksToStop(route([("cycling", walk), ("transit", ride)]), segmentIndex: 1))
    }

    @Test func timetabledRemainingAnchorsOnTheRideArrivalPlusWhatFollows() {
        var withArrival = segments
        withArrival[1].endMs = ms("2026-10-25T12:18:00Z")
        let durations = [240.0, 480, 150]
        #expect(TransitProgress.timetabledRemaining(nav, segments: withArrival, durations: durations, s: 100, nowMs: departure) == 630)
        #expect(TransitProgress.timetabledRemaining(nav, segments: withArrival, durations: durations, s: 2400, nowMs: departure) == nil)
    }

    @Test func theTimeLeftAtTheStopCountsTheWaitForTheRide() {
        var withArrival = segments
        withArrival[1].endMs = ms("2026-10-25T12:18:00Z")
        let waiting = TransitProgress.summarize(nav, puck(nav, 290), segments: withArrival, durations: [240, 480, 150], nowMs: departure - 480_000)
        #expect(waiting.remainingSeconds == 16 * 60 + 150)
    }

    @Test func givesARideABoardingStepAtItsFirstStop() {
        let boarded = NavSegmentInput(mode: "transit", geometry: ride).withBoardingStep(departureStop: "Tryon")
        #expect(boarded.instructions.map(\.type) == ["board"])
        #expect(boarded.instructions.first?.streetName == "Tryon")
        #expect(boarded.instructions.first?.coordinate == ride[0])
        let withStep = NavRoute([NavSegmentInput(mode: "walking", geometry: walk), boarded])
        #expect(withStep.steps.map { Int($0.startDistance.rounded()) } == [300])
    }

    @Test func minutesUntilRoundsUpAndSaysNothingOnceImminent() {
        #expect(TransitProgress.minutesUntil(departure + 61_000, nowMs: departure) == 2)
        #expect(TransitProgress.minutesUntil(departure + 45_000, nowMs: departure) == 1)
        #expect(TransitProgress.minutesUntil(departure + 20_000, nowMs: departure) == nil)
        #expect(TransitProgress.minutesUntil(departure - 60_000, nowMs: departure) == nil)
        #expect(TransitProgress.minutesUntil(nil, nowMs: departure) == nil)
    }
}

struct TransitStageTextTests {
    private let t: Translator = { key, params in
        let last = String(key.split(separator: ".").last!)
        return params.isEmpty ? last : "\(last) \(params.values.map { "\($0)" }.joined(separator: ","))"
    }

    private func riding(stopsLeft: Int = 4, alighting: Bool = false) -> TransitStage {
        .riding(TransitRide(segmentIndex: 1, stopsLeft: stopsLeft, passed: 2, nextStop: "Halsey St", alight: "Tillary St", arrivalMs: nil,
                            remaining: 1200, alighting: alighting))
    }

    @Test func countsDownToADepartureThenSaysDepartingNow() {
        let soon = TransitStage.wait(TransitBoarding(segmentIndex: 1, stop: "Halsey St", departureMs: 240_000))
        #expect(TransitStageText.headline(soon, nowMs: 0, translate: t) == "departsIn 4m")
        let now = TransitStage.wait(TransitBoarding(segmentIndex: 1, stop: "Halsey St", departureMs: 20_000))
        #expect(TransitStageText.headline(now, nowMs: 0, translate: t) == "departingNow")
    }

    @Test func saysWhenToGetOff() {
        #expect(TransitStageText.headline(riding(), nowMs: 0, translate: t) == "getOffAt Tillary St")
        #expect(TransitStageText.headline(riding(stopsLeft: 1), nowMs: 0, translate: t) == "getOffNext")
        #expect(TransitStageText.headline(riding(alighting: true), nowMs: 0, translate: t) == "getOffNow")
    }

    @Test func leavesAMissedStopToTheFullCard() {
        #expect(TransitStageText.headline(.missedStop(segmentIndex: 1, alight: "Tillary St"), nowMs: 0, translate: t) == nil)
    }

    @Test func chainsLineNamesSkippingUnnamedOnes() {
        let then: Translator = { _, p in "\(p["lines"]!), then the \(p["line"]!)" }
        #expect(TransitStageText.lineSequence(["A"], translate: then) == "A")
        #expect(TransitStageText.lineSequence(["A", "F", "7"], translate: then) == "A, then the F, then the 7")
        #expect(TransitStageText.lineSequence(["", "F", ""], translate: then) == "F")
        #expect(TransitStageText.lineSequence([""], translate: then) == "")
    }

    @Test func compactDurations() {
        #expect([30, 240, 3900, 7200].map { DurationFormat.compact($0) } == ["<1m", "4m", "1h 5m", "2h"])
    }
}

struct TransitAnnouncementTests {
    private let ride = AnnouncedRide(
        lineName: "Q", headsign: "96 St", directionLabel: "Uptown",
        boardingPosition: StationGuidance.BoardingPosition(section: "front", fraction: 0.9, savesSeconds: 40, toward: "exit",
                                                           landmark: "the Canal St & 6 Av · NE", platformWalkSeconds: 45)
    )

    private func waiting(_ departureMs: Double) -> TransitStage {
        .wait(TransitBoarding(segmentIndex: 1, stop: "Canal St", departureMs: departureMs))
    }

    @Test func namesTheBoardingStopAndWhereToStandWithTimeToWalkThere() {
        #expect(TransitAnnouncement.prompt(waiting(200_000), event: .wait, ride: ride, nowMs: 0) == TransitPrompt(
            event: .wait, line: "Q", headsign: "96 St", direction: "Uptown", stop: "Canal St",
            boarding: BoardingCue(section: "front", target: .init(kind: "exit", name: "Canal St & 6 Av"), waitSeconds: 200)
        ))
    }

    @Test func dropsTheWalkTimeWhenTheVehicleIsTooClose() {
        let prompt = TransitAnnouncement.prompt(waiting(60_000), event: .wait, ride: ride, nowMs: 0)
        #expect(prompt.boarding != nil)
        #expect(prompt.boarding?.waitSeconds == nil)
    }

    @Test func namesTheAlightingOrMissedStopOnceAboard() {
        let riding = TransitStage.riding(TransitRide(segmentIndex: 1, stopsLeft: 1, passed: 3, nextStop: "57 St", alight: "57 St",
                                                     arrivalMs: nil, remaining: 500, alighting: false))
        let said = TransitAnnouncement.prompt(riding, event: .alightNext, ride: ride, nowMs: 0)
        #expect(said.stop == "57 St")
        #expect(said.boarding == nil)
        #expect(TransitAnnouncement.prompt(.missedStop(segmentIndex: 1, alight: "57 St"), event: .missedStop, ride: ride, nowMs: 0).stop == "57 St")
    }

    @Test func leavesTheLineBlankWhenTheSegmentIsGone() {
        let gone = TransitStage.missedVehicle(TransitBoarding(segmentIndex: 1, stop: "Canal St", departureMs: 0))
        let prompt = TransitAnnouncement.prompt(gone, event: .missedVehicle, ride: nil, nowMs: 0)
        #expect(prompt.line == "")
        #expect(prompt.stop == "Canal St")
    }

    @Test func isPressingToGetOffNowOrAfterMissingSomething() {
        #expect([TransitEvent.alightNow, .missedVehicle, .missedStop].allSatisfy(TransitAnnouncement.isPressing))
        #expect(![TransitEvent.wait, .alightNext].contains(where: TransitAnnouncement.isPressing))
    }

    private func board(headsign: String? = nil, direction: String? = nil, boarding: BoardingCue? = nil) -> String {
        Phrases.text(.transit(TransitPrompt(event: .wait, line: "A", headsign: headsign, direction: direction, stop: "42 St", boarding: boarding)),
                     metric: false, translate: GuidanceTranslator.en)
    }

    @Test func boardingSaysTheSignedDirectionThenTheTerminalThenTheLine() {
        #expect(board(headsign: "Inwood-207 St", direction: "Uptown & The Bronx") == "Board the A, Uptown & The Bronx")
        #expect(board(headsign: "Inwood-207 St") == "Board the A toward Inwood-207 St")
        #expect(board() == "Board the A")
    }

    @Test func boardingSaysWhereToStandAndWhatItLinesTheRiderUpWith() {
        let cue = BoardingCue(section: "front", target: .init(kind: "exit", name: "Canal St"), waitSeconds: nil)
        #expect(board(headsign: "Far Rockaway", boarding: cue) == "Board the A toward Far Rockaway. Board near the front for the Canal St exit")
        #expect(board(boarding: BoardingCue(section: "front", target: .init(kind: "transfer", name: "7"))) == "Board the A. Board near the front for the 7")
        #expect(board(boarding: BoardingCue(section: "front")) == "Board the A. Board near the front")
    }

    @Test func withMinutesToSpareSendsTheRiderAlongThePlatformFirst() {
        let cue = BoardingCue(section: "back", target: .init(kind: "exit", name: "Canal St"), waitSeconds: 270)
        #expect(board(boarding: cue) == "Board the A. You have 4 min, walk to the back of the platform for the Canal St exit")
        #expect(board(boarding: BoardingCue(section: "back", waitSeconds: 270)) == "Board the A. You have 4 min, walk to the back of the platform")
    }

    @Test func missedEventsNameTheLineOrStop() {
        let left = Phrases.text(.transit(TransitPrompt(event: .missedVehicle, line: "A", stop: "42 St")), metric: false, translate: GuidanceTranslator.en)
        #expect(left == "The A has left. Catch the next one or find another way")
        #expect(Phrases.text(.vehicleQuestion(vehicle: "bus"), metric: false, translate: GuidanceTranslator.en) == "Which bus are you on?")
    }
}

struct AboardTests {
    private let riding = TransitStage.riding(TransitRide(segmentIndex: 2, stopsLeft: 2, passed: 1, nextStop: "", alight: "", arrivalMs: nil,
                                                         remaining: 0, alighting: false))
    private let missedVehicle = TransitStage.missedVehicle(TransitBoarding(segmentIndex: 2, stop: "Canal St", departureMs: 5000))

    @Test func isTheRideWhileRidingOrPastTheStopOnIt() {
        #expect(Aboard.segment(riding, puckSegment: nil, fixAgeMs: nil) == 2)
        #expect(Aboard.segment(.missedStop(segmentIndex: 2, alight: "Canal St"), puckSegment: 2, fixAgeMs: 0) == 2)
        #expect(Aboard.segment(.missedStop(segmentIndex: 2, alight: "Canal St"), puckSegment: 3, fixAgeMs: 0) == nil)
    }

    @Test func assumesTheRiderLeftWithTheVehicleWhenThereIsNoRecentFix() {
        #expect(Aboard.segment(missedVehicle, puckSegment: 1, fixAgeMs: nil) == 2)
        #expect(Aboard.segment(missedVehicle, puckSegment: 1, fixAgeMs: Aboard.outOfSightMs + 1) == 2)
        #expect(Aboard.segment(missedVehicle, puckSegment: 1, fixAgeMs: Aboard.outOfSightMs) == nil)
    }

    @Test func isNothingWhileWaitingOrOffTransit() {
        #expect(Aboard.segment(.wait(TransitBoarding(segmentIndex: 2, stop: "Canal St", departureMs: 5000)), puckSegment: 2, fixAgeMs: 0) == nil)
        #expect(Aboard.segment(nil, puckSegment: 2, fixAgeMs: 0) == nil)
    }

    @Test func startsASeenRideHereAndAnUnseenOneAtItsFirstStop() {
        let stops = [RideStop(key: "a", name: "a", s: 400), RideStop(key: "b", name: "b", s: 900)]
        #expect(Aboard.rideStart(riding, stops: stops, puckS: 450, nowMs: 9000) == (450, 9000))
        #expect(Aboard.rideStart(missedVehicle, stops: stops, puckS: 380, nowMs: 9000) == (400, 5000))
    }
}

struct AlightWatchTests {
    private let T = 1_000_000.0

    private func run(_ watch: inout AlightWatch, alighting: Bool = false, offLine: Bool = false, walking: Bool = false,
                     from: Double, for duration: Double) -> Double? {
        var t = from
        while t <= from + duration {
            if watch.update(AlightSignals(nowMs: t, alighting: alighting, offLine: offLine, walking: walking)) { return t - from }
            t += 1000
        }
        return nil
    }

    private func fix(s: Double = 2250, accuracy: Double = 10, offset: Double = 120) -> RideFix {
        RideFix(t: T, s: s, accuracy: accuracy, offset: offset)
    }

    @Test func aPreciseFixWellOffTheLineBesideTheAlightingStop() {
        #expect(AlightWatch.offLineNear(fix(), speed: 1.3, alightS: 2300, nowMs: T + 2000))
    }

    @Test func notOnTheLineNotFarAlongItNotFastNotCoarseNotStale() {
        #expect(!AlightWatch.offLineNear(fix(offset: 30), speed: 1.3, alightS: 2300, nowMs: T))
        #expect(!AlightWatch.offLineNear(fix(s: 1500), speed: 1.3, alightS: 2300, nowMs: T))
        #expect(!AlightWatch.offLineNear(fix(), speed: 12, alightS: 2300, nowMs: T))
        #expect(!AlightWatch.offLineNear(fix(accuracy: 300), speed: 1.3, alightS: 2300, nowMs: T))
        #expect(!AlightWatch.offLineNear(fix(), speed: 1.3, alightS: 2300, nowMs: T + 30_000))
        #expect(!AlightWatch.offLineNear(nil, speed: nil, alightS: 2300, nowMs: T))
    }

    @Test func offTheLineBesideTheStopForAFewSecondsIsOffTheVehicle() {
        var watch = AlightWatch()
        #expect(run(&watch, offLine: true, from: T, for: 20_000) == AlightWatch.offLineMs)
    }

    @Test func walkingCountsOnlyAtTheStop() {
        var away = AlightWatch()
        #expect(run(&away, walking: true, from: T, for: 60_000) == nil)
        var atStop = AlightWatch()
        #expect(run(&atStop, alighting: true, walking: true, from: T, for: 20_000) == AlightWatch.walkingMs)
    }

    @Test func aLongStandAtTheConfirmedStopMovesOnByItself() {
        var watch = AlightWatch()
        #expect(run(&watch, alighting: true, from: T, for: 120_000) == AlightWatch.atStopMs)
    }

    @Test func aBreakInTheSignalStartsTheCountAgain() {
        var watch = AlightWatch()
        #expect(run(&watch, offLine: true, from: T, for: AlightWatch.offLineMs - 2000) == nil)
        _ = watch.update(AlightSignals(nowMs: T + AlightWatch.offLineMs))
        #expect(run(&watch, offLine: true, from: T + AlightWatch.offLineMs + 1000, for: AlightWatch.offLineMs - 2000) == nil)
    }
}

struct AfterRideTests {
    private let walk = StationGuidance.Walk(estimate: false, seconds: 80)
    private var exit: StationGuidance.Access {
        StationGuidance.Access(walk: walk, name: "Exit 3", ref: nil, cornerLabel: "Atlantic Av & 4th Av · SE corner")
    }
    private var change: StationGuidance.Transfer {
        StationGuidance.Transfer(class: "in_station", surfaces: false, reentryFree: nil, seconds: 150, source: "graph", walk: walk)
    }
    private let n = AfterRideSegment(guided: .init(mode: "transit", routeType: "subway", lineName: "N", headsign: "Coney Island"),
                                     arrivalStop: "Atlantic Av")
    private let toDestination = AfterRideSegment(guided: .init(mode: "walking"), duration: 240, endLabel: "Barclays Center")

    private func walking(_ seconds: Double) -> AfterRideSegment { AfterRideSegment(guided: .init(mode: "walking"), duration: seconds) }

    @Test func theWalkOutNamesTheDestinationAndTheExitToLeaveBy() {
        #expect(AfterRide.of([n, toDestination], index: 0) == .walk(seconds: 240, to: "Barclays Center", exit: nil))
        var leaving = n
        leaving.guided.exit = exit
        #expect(AfterRide.of([leaving, toDestination], index: 0) == .walk(seconds: 240, to: "Barclays Center", exit: "Atlantic Av & 4th Av · SE corner"))
        leaving.guided.exit?.cornerLabel = nil
        #expect(AfterRide.of([leaving, toDestination], index: 0) == .walk(seconds: 240, to: "Barclays Center", exit: "Exit 3"))
    }

    @Test func aChangeNamesTheNextLineByItsPlatformSignWithTheTransferWhenKnown() {
        var two = AfterRideSegment(guided: .init(mode: "transit", routeType: "subway", lineName: "2", headsign: "Flatbush Av",
                                                 directionLabel: "Brooklyn", transfer: change), lineColor: "#EE352E")
        let line = NextLine(name: "2", color: "#EE352E", textColor: nil, toward: "Brooklyn")
        #expect(AfterRide.of([n, walking(150), two], index: 0) == .transfer(line: line, transfer: change, walkSec: nil))
        two.guided.transfer = nil
        #expect(AfterRide.of([n, two], index: 0) == .transfer(line: line, transfer: nil, walkSec: nil))
    }

    @Test func withoutStationDataAChangeToABusSaysHowLongTheWalkIs() {
        let bus = AfterRideSegment(guided: .init(mode: "transit", routeType: "3", lineName: "B63", headsign: "Bay Ridge"))
        let line = NextLine(name: "B63", toward: "Bay Ridge")
        #expect(AfterRide.of([n, walking(180), bus], index: 0) == .transfer(line: line, transfer: nil, walkSec: 180))
    }

    @Test func anotherModeOrNothingAtAllAfterTheRide() {
        let bike = AfterRideSegment(guided: .init(mode: "cycling"), duration: 600, endLabel: "Home")
        #expect(AfterRide.of([n, bike], index: 0) == .travel(mode: "cycling", seconds: 600, to: "Home"))
        #expect(AfterRide.of([n], index: 0) == .arrive(to: "Atlantic Av"))
        #expect(AfterRide.of([toDestination], index: 0) == nil)
    }
}

struct StationGuideTests {
    private func step(_ instruction: String, _ duration: Double) -> StationGuidance.Step {
        StationGuidance.Step(type: "walk", instruction: instruction, duration: duration, distance: duration, fromLevel: -1, toLevel: -1)
    }

    private func walk(_ steps: [StationGuidance.Step], estimate: Bool = false) -> StationGuidance.Walk {
        StationGuidance.Walk(estimate: estimate, seconds: 82, geometry: [[0, 0], [1, 1]], steps: steps)
    }

    private func transfer(_ walk: StationGuidance.Walk) -> StationGuidance.Transfer {
        StationGuidance.Transfer(class: "in_station", surfaces: false, reentryFree: nil, seconds: 82, source: "graph", walk: walk)
    }

    private var trip: [StationGuidance.Segment] {
        let change = walk([step("Follow signs for the 7", 30), step("Take the stairs down", 10), step("Board the 7", 0)])
        return [
            .init(mode: "walking"),
            .init(mode: "transit", entrance: .init(walk: walk([step("Go through the fare gates", 10)]))),
            .init(mode: "walking"),
            .init(mode: "transit", transfer: transfer(change), exit: .init(walk: walk([step("Take exit 2", 20)]))),
            .init(mode: "walking"),
        ]
    }

    private func toStop(_ index: Int) -> TransitStage { .toStop(TransitBoarding(segmentIndex: index, stop: "Times Sq", departureMs: 600_000)) }
    private func waiting(_ index: Int) -> TransitStage { .wait(TransitBoarding(segmentIndex: index, stop: "Times Sq", departureMs: 600_000)) }

    @Test func guidesAChangeBetweenRidesAsSoonAsTheRiderHeadsForTheNextOne() {
        #expect(StationGuide.target(trip, stage: toStop(3), current: (2, 5))?.key == "transfer:3")
    }

    @Test func guidesFromTheEntranceOnceTheRiderIsAtTheStation() {
        #expect(StationGuide.target(trip, stage: toStop(1), current: (0, 100)) == nil)
        #expect(StationGuide.target(trip, stage: waiting(1), current: (0, 300))?.kind == .access)
    }

    @Test func guidesOutToTheStreetUntilGPSSeesTheRiderWalkingAway() {
        #expect(StationGuide.target(trip, stage: nil, current: (4, 0))?.key == "egress:3")
        #expect(StationGuide.target(trip, stage: nil, current: (4, StationGuide.streetResumeMeters)) == nil)
    }

    @Test func neverNarratesAnEstimate() {
        let guessed: [StationGuidance.Segment] = [.init(mode: "transit"), .init(mode: "transit", transfer: transfer(walk([step("x", 5)], estimate: true)))]
        #expect(StationGuide.target(guessed, stage: waiting(1), current: nil) == nil)
    }
}

struct VehicleApproachTests {
    private let T = ms("2026-12-02T17:42:00Z")
    private let walk = F.polyline([(0, 300)])
    private var ride: [Coordinates] { F.polyline([(90, 3000)], from: walk.last!) }
    private var nav: NavRoute { route([("walking", walk), ("transit", ride)]) }
    private var path: BoardingPath { BoardingPath(route: nav.line, boardS: 300, alightS: 3300, stop: ride[0]) }
    private let pace = 6.0

    /// West of the stop, on the street the bus arrives by.
    private func upstream(_ meters: Double) -> VehicleFix { VehicleFix(position: Geodesy.offset(ride[0], meters: meters, headingDeg: 270), atMs: T) }
    private func along(_ s: Double) -> VehicleFix { VehicleFix(position: nav.point(at: s), atMs: T) }
    private func coming(_ meters: Double) -> Approach { Approach(meters: meters, passed: false, atMs: T) }

    @Test func aVehicleStillComingHasNotPassed() {
        let approach = VehicleApproach.approach(path, fix: upstream(800), nowMs: T)!
        #expect(!approach.passed)
        #expect(close(approach.meters, 800, 5))
    }

    @Test func aVehicleOnTheRideBeyondTheStopHasLeftItButNotOneAtItOrFarAlong() {
        #expect(VehicleApproach.approach(path, fix: along(500), nowMs: T)!.passed)
        #expect(!VehicleApproach.approach(path, fix: along(330), nowMs: T)!.passed)
        #expect(!VehicleApproach.approach(path, fix: along(2000), nowMs: T)!.passed)
    }

    @Test func anOldFixSaysNothing() {
        #expect(VehicleApproach.approach(path, fix: upstream(800), nowMs: T + 3 * 60_000) == nil)
    }

    @Test func aLapsedPredictionGivesWayToTheDistanceStillToCover() {
        #expect(VehicleApproach.liveDepartureMs(coming(800), feedMs: T - 60_000, paceMps: pace, nowMs: T) > T + 2 * 60_000)
        #expect(VehicleApproach.liveDepartureMs(coming(10), feedMs: T - 5 * 60_000, paceMps: pace, nowMs: T) > T)
    }

    @Test func aPredictionStillToComeStandsUnlessTheVehicleIsTooFarToMakeIt() {
        #expect(VehicleApproach.liveDepartureMs(coming(300), feedMs: T + 5 * 60_000, paceMps: pace, nowMs: T) == T + 5 * 60_000)
        #expect(VehicleApproach.liveDepartureMs(coming(3000), feedMs: T + 60_000, paceMps: pace, nowMs: T, closingMps: 0) > T + 5 * 60_000)
        #expect(VehicleApproach.liveDepartureMs(coming(3000), feedMs: T + 60_000, paceMps: pace, nowMs: T) == T + 60_000)
        #expect(VehicleApproach.liveDepartureMs(coming(3000), feedMs: T + 4 * 60_000, paceMps: pace, nowMs: T, closingMps: 15) == T + 4 * 60_000)
        #expect(VehicleApproach.liveDepartureMs(coming(9000), feedMs: T + 6 * 60_000, paceMps: pace, nowMs: T, closingMps: 0) == T + 6 * 60_000)
    }

    @Test func aVehiclePastTheStopLeftWhenSeenUnlessOnAnEarlierTripOfItsBlock() {
        let passing = Approach(meters: 200, passed: true, atMs: T)
        #expect(VehicleApproach.liveDepartureMs(passing, feedMs: T + 60_000, paceMps: pace, nowMs: T) == T)
        #expect(!VehicleApproach.hasLeft(passing, feedMs: T + 11 * 60_000, nowMs: T))
        #expect(VehicleApproach.liveDepartureMs(passing, feedMs: T + 11 * 60_000, paceMps: pace, nowMs: T) == T + 11 * 60_000)
    }

    @Test func ridePaceKeepsATimetableGlitchToABelievableSpeed() {
        #expect(VehicleApproach.ridePace(path, startMs: T, endMs: T + 500_000) == 6)
        #expect(VehicleApproach.ridePace(path, startMs: T, endMs: T) == 20)
        #expect(VehicleApproach.ridePace(path, startMs: T, endMs: T + 10_000_000) == 3)
    }

    @Test func retimedRunHoldsLaterCallsBackByTheExtraWait() {
        let run = VehicleCandidate(tripId: "a", line: "HOP", departureMs: T, calls: [VehicleCall(stop: "S1", timeMs: T + 120_000)])
        let later = VehicleApproach.retimedRun(run, departureMs: T + 180_000)
        #expect(later.departureMs == T + 180_000)
        #expect(later.calls[0].timeMs == T + 300_000)
    }

    @Test func closingSpeedOverEnoughFixes() {
        let samples = [ClosingSample(atMs: T, meters: 3000), ClosingSample(atMs: T + 30_000, meters: 2700)]
        #expect(VehicleApproach.closingSpeed(samples + [ClosingSample(atMs: T + 100_000, meters: 2000)]) == 10)
        #expect(VehicleApproach.closingSpeed(samples) == nil)
        #expect(VehicleApproach.closingSpeed([ClosingSample(atMs: T, meters: 1000), ClosingSample(atMs: T + 90_000, meters: 1500)]) == 0)
    }
}

struct VehicleSwitchTests {
    private let T = ms("2026-10-29T12:00:00Z")
    private func min(_ n: Double) -> Double { T + n * 60_000 }
    private let known = ["S1", "S2", "S3", "S4"]
    private let walk = F.polyline([(0, 300)])
    private var ride: [Coordinates] { F.polyline([(90, 3000)], from: walk.last!) }
    private var nav: NavRoute { route([("walking", walk), ("transit", ride)]) }

    private var segment: TransitSegmentInput {
        let route = nav
        let stop = { (id: String, name: String, s: Double, at: Double) in
            TransitStopInput(id: id, name: name, location: route.point(at: s), arrivalMs: self.min(at))
        }
        return TransitSegmentInput(
            mode: "transit", startMs: min(0), endMs: min(8), duration: 480, tripId: "planned", lineName: "3",
            departureStop: TransitStopInput(id: "S0", name: "Board", location: ride[0]),
            arrivalStop: TransitStopInput(id: "S4", name: "Alight", location: ride.last, arrivalMs: min(8)),
            intermediateStops: [stop("S1", "First", 1000, 2), stop("S2", "Second", 1800, 4), stop("S3", "Third", 2600, 6)]
        )
    }

    /// A run leaving `dep` minutes past the hour; a local calls everywhere two minutes apart.
    private func run(_ tripId: String, _ line: String, _ dep: Double, express: Bool = false) -> VehicleCandidate {
        let calls = express
            ? [VehicleCall(stop: "S2", timeMs: min(dep + 3)), VehicleCall(stop: "S4", timeMs: min(dep + 6))]
            : known.enumerated().map { VehicleCall(stop: $1, timeMs: min(dep + 2 * Double($0 + 1))) }
        return VehicleCandidate(tripId: tripId, line: line, departureMs: min(dep), calls: calls)
    }

    private func decide(_ candidates: [VehicleCandidate], _ evidence: RideEvidence) -> VehicleVerdict {
        let ranked = VehicleSwitch.rank(CandidateSet(candidates: candidates, known: known), evidence: evidence, plannedTripId: "planned", nowMs: min(10))
        return VehicleSwitch.verdict(ranked, alightStop: "S4")
    }

    private func outcome(_ verdict: VehicleVerdict) -> String {
        switch verdict {
        case .unknown: "unknown"
        case .settled(let c): "settled \(c.tripId)"
        case .guess(let c): "guess \(c.tripId)"
        case .ask(let options): "ask \(options.map(\.candidate.tripId).joined(separator: ","))"
        }
    }

    @Test func anEarlierOrLaterRunOfThePlannedLineIsTakenOutright() {
        #expect(outcome(decide([run("earlier", "3", -4), run("planned", "3", 0)], RideEvidence(boardedAtMs: min(-4) + 10_000))) == "settled earlier")
        #expect(outcome(decide([run("planned", "3", 0), run("later", "3", 6), run("last", "3", 12)], RideEvidence(boardedAtMs: min(6) + 20_000)))
            == "settled later")
    }

    @Test func thePlannedRunBoardedOnTimeStays() {
        let candidates = [run("earlier", "3", -5), run("planned", "3", 0), run("later", "3", 5)]
        #expect(outcome(decide(candidates, RideEvidence(boardedAtMs: min(0) + 15_000))) == "settled planned")
    }

    @Test func anInterchangeableLineLeavingWhenTheRiderDidIsTaken() {
        #expect(outcome(decide([run("planned", "3", 0), run("two", "2", 3)], RideEvidence(boardedAtMs: min(3)))) == "settled two")
    }

    @Test func twoLinesLeavingTogetherAreGuessedOrAskedAbout() {
        let both = [run("planned", "3", 0), run("two", "2", 0.5), run("far", "3", 9)]
        #expect(outcome(decide(both, RideEvidence(boardedAtMs: min(0.3)))) == "guess planned")
        var short = run("two", "2", 0.5)
        short.calls.removeAll { $0.stop == "S4" }
        #expect(outcome(decide([run("planned", "3", 0), short, run("far", "3", 9)], RideEvidence(boardedAtMs: min(0.3)))) == "ask planned,two")
    }

    @Test func dwellsAndRunThroughsTellALocalFromAnExpress() {
        let candidates = [run("planned", "3", 0, express: true), run("two", "2", 0.5)]
        #expect(outcome(decide(candidates, RideEvidence(boardedAtMs: min(0.3)))).hasPrefix("guess"))
        let dwelled = RideEvidence(boardedAtMs: min(0.3), stops: [StopObservation(stop: "S1", atMs: min(2.5), dwelled: true)])
        #expect(outcome(decide(candidates, dwelled)) == "settled two")
        let ranThrough = RideEvidence(boardedAtMs: min(0.3), stops: [StopObservation(stop: "S1", atMs: min(1.5), dwelled: false),
                                                                     StopObservation(stop: "S2", atMs: min(3), dwelled: true)])
        #expect(outcome(decide(candidates, ranThrough)) == "settled planned")
    }

    @Test func aLiveVehicleFarFromTheRiderIsRuledOut() {
        var planned = run("planned", "3", 0)
        planned.position = VehicleFix(position: nav.point(at: 0), atMs: min(10))
        let evidence = RideEvidence(boardedAtMs: min(0.3), position: nav.point(at: 1500), positionMs: min(10))
        #expect(outcome(decide([planned, run("two", "2", 0.5)], evidence)) == "settled two")
    }

    @Test func leavingThePlannedPathRulesOutRunsThatFollowIt() {
        let candidates = [run("planned", "3", 0), run("two", "2", 0.5, express: true)]
        #expect(outcome(decide(candidates, RideEvidence(boardedAtMs: min(0.3), divergedBefore: "S1"))) == "settled two")
    }

    @Test func withNoBoardingFixAsksOrGuessesBetweenRunsSeenOffThePlatform() {
        var short = run("short", "5", 2)
        short.calls = [VehicleCall(stop: "S1", timeMs: min(4))]
        let bracket = RideEvidence(seenAtBoardMs: min(-1), ridingSinceMs: min(5))
        let verdict = decide([run("missed", "3", -4), short, run("planned", "3", 4)], bracket)
        guard case .ask(let options) = verdict else { Issue.record("expected a question, got \(outcome(verdict))"); return }
        #expect(options.map(\.candidate.tripId).sorted() == ["planned", "short"])
        #expect(outcome(decide([run("two", "2", 2), run("planned", "3", 4)], bracket)).hasPrefix("guess"))
    }

    @Test func nothingToGoOnKeepsThePlan() {
        #expect(decide([], RideEvidence(boardedAtMs: min(0))) == .unknown)
    }

    @Test func observerReadsTheBoardingMomentAndEachStopAsDwelledOrPassed() {
        let route = nav
        let observer = RideObserver(TransitProgress.rideStops(route, segmentIndex: 1, segment: segment))
        var now = min(-1)
        let at = { (s: Double, speed: Double) in
            observer.update(RideSample(s: s, speed: speed, snapped: true, position: route.point(at: s), nowMs: now))
        }
        while now < min(1) { at(300, 0); now += 1000 }
        var s = 300.0
        let travel = { (to: Double) in
            while s < to { at(s, 10); s += 10; now += 1000 }
        }
        travel(1000)
        for _ in 0..<15 { at(1000, 0); now += 1000 }
        travel(2700)
        let seen = observer.evidence()
        #expect(abs(seen.boardedAtMs! - min(1)) < 5000)
        #expect(seen.stops.map(\.stop) == ["S1", "S2", "S3"])
        #expect(seen.stops.map(\.dwelled) == [true, false, false])
    }

    @Test func observerMarksWhereTheRiderLeftThePlannedPath() {
        let route = nav
        let observer = RideObserver(TransitProgress.rideStops(route, segmentIndex: 1, segment: segment))
        var now = min(0)
        observer.update(RideSample(s: 300, speed: 0, snapped: true, position: route.point(at: 300), nowMs: now))
        now += 10_000
        observer.update(RideSample(s: 400, speed: 10, snapped: true, position: route.point(at: 400), nowMs: now))
        for _ in 0..<40 {
            now += 1000
            observer.update(RideSample(s: 400, speed: 10, snapped: false, position: route.point(at: 400), nowMs: now))
        }
        #expect(observer.evidence().divergedBefore == "S1")
    }

    @Test func retargetingTakesTheRunItsTimesAndOnlyTheStopsItCallsAt() {
        var two = run("two", "2", 3, express: true)
        two.color = "00933C"
        let next = VehicleSwitch.retargetedRide(segment, candidate: two, known: known)
        #expect(next.tripId == "two")
        #expect(next.lineName == "2")
        #expect(next.lineColor == "00933C")
        #expect(next.duration == 360)
        #expect(next.startMs == min(3))
        #expect(next.endMs == min(9))
        #expect(next.intermediateStops.map(\.name) == ["Second"])
        #expect(next.arrivalStop?.arrivalMs == min(9))
    }

    @Test func retargetingShiftsStopsItKnowsNothingAboutWithTheDeparture() {
        let next = VehicleSwitch.retargetedRide(segment, candidate: VehicleCandidate(tripId: "later", line: "3", departureMs: min(5)), known: [])
        #expect(next.intermediateStops.map(\.arrivalMs) == [min(7), min(9), min(11)])
        #expect(next.endMs == min(13))
    }

    @Test func endedAtEndsTheRideAtTheStopTrimmingItsStopsAndShape() {
        var full = segment
        full.geometry = ride
        full.distance = 3000
        let short = VehicleSwitch.endedAt(full, exit: "S2", atMs: min(5))!
        #expect(short.arrivalStop?.name == "Second")
        #expect(short.arrivalStop?.arrivalMs == min(5))
        #expect(short.intermediateStops.map(\.name) == ["First"])
        #expect(short.endMs == min(5))
        #expect(short.duration == 300)
        #expect(close(short.distance!, 1500, 5))
        #expect(Geodesy.distanceMeters(short.geometry.last!, segment.intermediateStops[1].location!) < 5)
        #expect(VehicleSwitch.endedAt(full, exit: "S9", atMs: min(5)) == nil)
    }

    private func board(_ candidates: [VehicleCandidate], known: [String]? = nil) -> CandidateSet {
        CandidateSet(candidates: candidates, known: known ?? self.known)
    }

    @Test func liveRunMovesTheWaitOnlyForTheBookedRunRetimedAndStillToCome() {
        #expect(VehicleSwitch.liveRun(segment, set: board([run("planned", "3", 6), run("other", "3", 0)]), nowMs: min(1))?.departureMs == min(6))
        var nearlyOnTime = run("planned", "3", 0)
        nearlyOnTime.departureMs = min(0) + 20_000
        #expect(VehicleSwitch.liveRun(segment, set: board([nearlyOnTime]), nowMs: min(-5)) == nil)
        #expect(VehicleSwitch.liveRun(segment, set: board([run("planned", "3", 2)]), nowMs: min(3)) == nil)
        #expect(VehicleSwitch.liveRun(segment, set: board([run("other", "3", 6)]), nowMs: min(1)) == nil)
    }

    @Test func retimingCarriesTheFeedsDelay() {
        var late = run("planned", "3", 6)
        late.realTime = true
        late.scheduledMs = min(0)
        let retimed = VehicleSwitch.retargetedRide(segment, candidate: late, known: known)
        #expect(retimed.realTimeData == true)
        #expect(retimed.delay == 360)
    }

    @Test func earlierRunTakesTheSoonestStillCatchable() {
        let candidates = [run("gone", "3", -6), run("sooner", "3", -4), run("soon", "3", -2), run("planned", "3", 0)]
        #expect(VehicleSwitch.earlierRun(segment, set: board(candidates), readyMs: min(-5), alightStop: "S4")?.tripId == "sooner")
    }

    @Test func earlierRunSkipsOneThatMissesTheStopOrGetsThereNoSooner() {
        var skips = run("skips", "3", -4)
        skips.calls = [VehicleCall(stop: "S2", timeMs: min(-1))]
        var slow = run("slow", "3", -4)
        slow.calls = [VehicleCall(stop: "S4", timeMs: min(8))]
        #expect(VehicleSwitch.earlierRun(segment, set: board([skips, slow, run("planned", "3", 0)]), readyMs: min(-5), alightStop: "S4") == nil)
    }

    @Test func earlierRunTakesAnotherLineOnlyWhenTheStopIsOnTheBoard() {
        #expect(VehicleSwitch.earlierRun(segment, set: board([run("other", "2", -3), run("planned", "3", 0)]), readyMs: min(-5), alightStop: "S4")?.tripId
            == "other")
        let blind = board([run("other", "2", -3), run("same", "3", -2)], known: [])
        #expect(VehicleSwitch.earlierRun(segment, set: blind, readyMs: min(-5), alightStop: "S4")?.tripId == "same")
    }

    @Test func theBookedRunRunningLateLetsAnEarlierDepartingRunWin() {
        #expect(VehicleSwitch.earlierRun(segment, set: board([run("next", "3", 3), run("planned", "3", 6)]), readyMs: min(1), alightStop: "S4")?.tripId
            == "next")
    }

    @Test func boardedRunTellsAnEarlierRunFromTheMissedPlansLaterOne() {
        let now = ms("2026-11-14T21:50:00-05:00")
        let minute = 60_000.0
        #expect(VehicleSwitch.boardedRun(plannedMs: now + 12 * minute, nowMs: now, wasMissed: false) == .earlier)
        #expect(VehicleSwitch.boardedRun(plannedMs: now + minute, nowMs: now, wasMissed: false) == nil)
        #expect(VehicleSwitch.boardedRun(plannedMs: now - 2 * minute, nowMs: now, wasMissed: false) == nil)
        #expect(VehicleSwitch.boardedRun(plannedMs: now - 5 * minute, nowMs: now, wasMissed: true) == .later)
    }
}

struct TransitStageDetailTests {
    private let segment = TransitSegmentInput(mode: "transit", lineName: "Blue", headsign: "I-485/South Blvd")

    @Test func waitingNamesTheLineAndWhereItsHeading() {
        let stage = TransitStage.wait(TransitBoarding(segmentIndex: 1, stop: "7th Street", departureMs: 0))
        #expect(TransitStageText.detail(stage, segment: segment) == "Blue → I-485/South Blvd")
    }

    @Test func ridingCountsTheStopsLeftAndNamesTheNext() {
        let ride = TransitRide(segmentIndex: 1, stopsLeft: 3, passed: 1, nextStop: "CTC/Arena", alight: "Stonewall", arrivalMs: nil,
                               remaining: 900, alighting: false)
        #expect(TransitStageText.detail(.riding(ride), segment: segment) == "Next: CTC/Arena · 3 stops")
        var last = ride
        last.stopsLeft = 1
        #expect(TransitStageText.detail(.riding(last), segment: segment) == "Stonewall")
    }
}

/// A ride moved onto another run carries the run's trip, line and times back into the planner segment guidance keeps.
struct RetargetedSegmentTests {
    private func iso(_ sec: Double) -> JSONValue { .string(ISODate.format(Date(timeIntervalSince1970: sec))) }

    private func ride() -> TimelineSegment {
        let stop = { (id: String, at: Double) -> JSONValue in
            .object(["id": .string(id), "name": .string(id), "arrivalTime": iso(at), "departureTime": iso(at)])
        }
        var segment = F.segment("transit", duration: 600)
        segment.startTime = Date(timeIntervalSince1970: 1000)
        segment.endTime = Date(timeIntervalSince1970: 1600)
        segment.lineName = "Blue"
        segment.transitDetails = .object([
            "trip": .object(["id": .string("blue-1")]),
            "departureStop": stop("a", 1000), "arrivalStop": stop("d", 1600),
            "stops": .array([stop("a", 1000), stop("b", 1200), stop("c", 1400), stop("d", 1600)]),
        ])
        return segment
    }

    @Test func takesTheRunsTripLineAndCallsAndDropsStopsItSkips() {
        var segment = ride()
        let candidate = VehicleCandidate(tripId: "gold-7", line: "Gold", color: "F2A900", textColor: "000000", routeType: nil, headsign: "Airport",
                                         departureMs: 1_120_000, calls: [VehicleCall(stop: "b", timeMs: 1_300_000), VehicleCall(stop: "d", timeMs: 1_700_000)])
        segment.ride(VehicleSwitch.retargetedRide(TransitSegmentInput(segment), candidate: candidate, known: ["b", "c", "d"]))
        let input = TransitSegmentInput(segment)
        #expect(input.tripId == "gold-7")
        #expect(input.lineName == "Gold")
        #expect(input.headsign == "Airport")
        #expect(input.startMs == 1_120_000)
        #expect(input.endMs == 1_700_000)
        #expect(input.intermediateStops.map(\.key) == ["b"])
        #expect(input.intermediateStops.first?.arrivalMs == 1_300_000)
        #expect(input.arrivalStop?.arrivalMs == 1_700_000)
        #expect(segment.raw["startTime"]?.stringValue == ISODate.format(Date(timeIntervalSince1970: 1120)))
    }
}

struct StationGuideStoreTests {
    private let segments: [StationGuidance.Segment] = [
        .init(mode: "walking"),
        .init(mode: "transit", entrance: .init(walk: StationGuidance.Walk(estimate: false, seconds: 40, geometry: [[0, 0], [1, 1]], steps: [
            StationGuidance.Step(type: "fare_gate", instruction: "Tap through the gates", duration: 10),
            StationGuidance.Step(type: "platform", instruction: "Walk along the platform", duration: 30),
        ]))),
    ]
    private let waiting = TransitStage.wait(TransitBoarding(segmentIndex: 1, stop: "7th Street", departureMs: 600_000))

    @MainActor @Test func speaksEachStepOnceAndStopsAfterTheLast() {
        let engine = GuidanceEngine(NavRoute([NavSegmentInput(mode: "walking", geometry: GuidanceFixtures.polyline([(0, 100)]))]))
        let guide = StationGuideStore()
        var spoken: [String] = []
        guide.onStep = { spoken.append($0) }
        guide.update(segments, stage: waiting, current: (0, 90), engine: engine, nowMs: 0)
        guide.update(segments, stage: waiting, current: (0, 90), engine: engine, nowMs: 1000)
        #expect(spoken == ["Tap through the gates"])
        guide.next(nowMs: 2000)
        #expect(guide.shown?.state.step == 1)
        guide.next(nowMs: 3000)
        #expect(guide.shown == nil)
        guide.update(segments, stage: waiting, current: (0, 90), engine: engine, nowMs: 4000)
        #expect(guide.shown == nil)
        #expect(spoken.count == 2)
    }
}

struct GuidanceDeclutterTests {
    @Test func hidesPlacesAndStationsButKeepsRoadNames() {
        #expect(GuidanceDeclutter.hides("poi-level-1", sourceLayer: "poi", stationStep: false))
        #expect(!GuidanceDeclutter.hides("road-label", sourceLayer: "transportation_name", stationStep: false))
        #expect(!GuidanceDeclutter.hides("guidance-arrow", sourceLayer: nil, stationStep: false))
    }

    @Test func bringsTheDoorSignsBackForAStationStepOnly() {
        let signs = ["Fixture dots", "Fixtures", "Indoor fixtures"]
        #expect(signs.allSatisfy { GuidanceDeclutter.hides($0, sourceLayer: "fixtures", stationStep: false) })
        #expect(signs.allSatisfy { !GuidanceDeclutter.hides($0, sourceLayer: "fixtures", stationStep: true) })
        #expect(GuidanceDeclutter.hides("poi-level-1", sourceLayer: "poi", stationStep: true))
    }
}
