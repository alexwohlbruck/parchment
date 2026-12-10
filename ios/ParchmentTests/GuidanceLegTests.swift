import Foundation
import Testing
#if canImport(Parchment)
@testable import Parchment
@testable import ParchmentKit
#else
@testable import GuidanceCore
#endif

/// The web's start-eligibility, leg-navigation and handoff tests.
private typealias F = GuidanceFixtures

struct GuidanceStartEligibilityTests {
    private static let now = 1_800_000_000_000.0
    private let drive = RouteSegment(mode: "driving", geometry: F.polyline([(0, 2000)]))
    private var walk: RouteSegment { RouteSegment(mode: "walking", geometry: F.polyline([(90, 500)], from: drive.geometry.last!)) }
    private var ride: RouteSegment { RouteSegment(mode: "transit", geometry: F.polyline([(0, 8000)], from: walk.geometry.last!)) }

    private func fix(_ position: Coordinates? = nil, accuracy: Double = 10, atMs: Double = now) -> PositionFix {
        PositionFix(position: position ?? drive.geometry[0], accuracy: accuracy, atMs: atMs)
    }

    /// A point `meters` east (negative: west) of the drive, `along` metres up it.
    private func besideDrive(_ meters: Double, along: Double = 1000) -> Coordinates {
        Geodesy.offset(Geodesy.offset(drive.geometry[0], meters: along, headingDeg: 0), meters: meters, headingDeg: 90)
    }

    private func eligibility(_ segments: [RouteSegment], _ fix: PositionFix?) -> StartEligibility {
        StartCorridor.eligibility(segments, fix: fix, nowMs: Self.now)
    }

    @Test func navigatesFromAnywhereAlongTheRoute() {
        #expect(eligibility([drive], fix(besideDrive(50, along: 1500))) == .navigate)
    }

    @Test func previewsAwayFromEveryPartOfTheRoute() {
        #expect(eligibility([drive], fix(besideDrive(400))) == .preview)
    }

    @Test func sizesTheCorridorByMode() {
        let position = Geodesy.offset(walk.geometry[10], meters: 120, headingDeg: 0)
        #expect(eligibility([walk], fix(position)) == .preview)
        #expect(eligibility([RouteSegment(mode: "driving", geometry: walk.geometry)], fix(position)) == .navigate)
    }

    @Test func poorAccuracyWidensTheCorridorUpToACap() {
        #expect(eligibility([drive], fix(besideDrive(200), accuracy: 80)) == .navigate)
        #expect(eligibility([drive], fix(besideDrive(400), accuracy: 1000)) == .preview)
        #expect(StartCorridor.width(mode: "walking", accuracy: 5000) == 175)
    }

    @Test func anySegmentOfAMultimodalTripCounts() {
        let onRide = Geodesy.offset(ride.geometry[300], meters: 30, headingDeg: 90)
        #expect(eligibility([drive, walk, ride], fix(onRide)) == .navigate)
    }

    @Test func isUnknownWithoutAFixOrWithAStaleOne() {
        #expect(eligibility([drive], nil) == .unknown)
        #expect(eligibility([drive], fix(besideDrive(5000), atMs: Self.now - StartCorridor.staleFixMs - 1)) == .unknown)
    }

    private func join(_ segments: [RouteSegment], _ position: Coordinates) -> JoinPlan {
        StartCorridor.joinPlan(segments, position: position, accuracy: 10)
    }

    @Test func followsAFixInsideTheCorridor() {
        #expect(join([drive], besideDrive(20)) == .onRoute)
    }

    @Test func plansAWayOntoTheNearestSegmentWithinReach() {
        #expect(join([drive, walk], besideDrive(-1500)) == .join(segmentIndex: 0))
    }

    @Test func waitsWhenTheRouteIsTooFarToJoin() {
        guard case .away = join([drive], besideDrive(20_000)) else { Issue.record("expected away"); return }
    }

    @Test func cannotPlanOntoATransitRide() {
        guard case .away = join([drive, walk, ride], Geodesy.offset(ride.geometry[400], meters: 1500, headingDeg: 90)) else {
            Issue.record("expected away")
            return
        }
    }
}

struct GuidanceLegNavigationTests {
    private let geometry = [Coordinates(lat: 40.71, lng: -74), Coordinates(lat: 40.72, lng: -74)]
    private func ride(legIndex: Int = 0, geometry: [Coordinates]? = nil) -> TimelineSegment {
        F.segment("transit", geometry: geometry ?? self.geometry, legIndex: legIndex, distance: 1000)
    }
    private func transfer(legIndex: Int = 0, distance: Double = 0) -> TimelineSegment {
        F.segment("walking", legIndex: legIndex, distance: distance, duration: 360)
    }

    @Test func startsATransitLegWithAStationaryTimedTransfer() {
        let option = F.trip([ride(), transfer(), ride()])
        #expect(LegNavigation.isNavigable(option, legIndex: 0))
        #expect(LegNavigation.nextNavigableLeg(option, after: -1) == 0)
        #expect(LegNavigation.nextNavigableLeg(option, after: 0) == nil)
    }

    @Test func rejectsMissingShapesForTravelBetweenStations() {
        #expect(!LegNavigation.isNavigable(F.trip([ride(), transfer(distance: 300), ride()]), legIndex: 0))
        #expect(!LegNavigation.isNavigable(F.trip([ride(geometry: [])]), legIndex: 0))
    }

    @Test func requiresAStationaryWalkToBeBetweenRides() {
        #expect(!LegNavigation.isNavigable(F.trip([transfer(), ride()]), legIndex: 0))
        #expect(!LegNavigation.isNavigable(F.trip([ride(), transfer()]), legIndex: 0))
        #expect(!LegNavigation.isNavigable(F.trip([transfer()]), legIndex: 0))
        #expect(!LegNavigation.isNavigable(F.trip([]), legIndex: 0))
    }

    @Test func selectsLaterNavigableLegsIndependently() {
        let option = F.trip([ride(legIndex: 0, geometry: []), ride(legIndex: 1), transfer(legIndex: 1), ride(legIndex: 1)])
        #expect(LegNavigation.nextNavigableLeg(option, after: -1) == 1)
        #expect(LegNavigation.nextNavigableLeg(option, after: 1) == nil)
    }

    @Test func keepsOrdinaryWalkingAndBikingTripsNavigable() {
        for mode in ["walking", "biking"] {
            #expect(LegNavigation.isNavigable(F.trip([F.segment(mode, geometry: geometry, distance: 1000)]), legIndex: 0))
        }
    }

    @Test func buildsTheLegsRouteFromItsShapedSegments() {
        let option = F.trip([ride(), transfer(), ride(legIndex: 1)])
        #expect(LegNavigation.route(option, legIndex: 0).segments.map(\.mode) == ["transit"])
    }
}

struct GuidanceHandoffTests {
    private let drive = F.polyline([(0, 500)])
    private var route: NavRoute {
        NavRoute([NavSegmentInput(mode: "driving", geometry: drive), NavSegmentInput(mode: "walking", geometry: F.polyline([(90, 200)], from: drive.last!))])
    }
    private let segments = [HandoffSegment(mode: "driving", duration: 60), HandoffSegment(mode: "walking", duration: 180, endLabel: "Cafe")]

    private func puck(_ s: Double, speed: Double = 10) -> PuckState {
        PuckState(position: route.point(at: s), bearing: 0, s: s, speed: speed, snapped: true, stepIndex: route.stepIndex(at: s), estimated: false)
    }

    @Test(arguments: [
        (HandoffSegment(mode: "driving"), HandoffSegment(mode: "walking"), HandoffKind.park),
        (HandoffSegment(mode: "cycling", ownership: "shared"), HandoffSegment(mode: "walking"), .dockBike),
        (HandoffSegment(mode: "biking"), HandoffSegment(mode: "walking"), .lockBike),
        (HandoffSegment(mode: "walking"), HandoffSegment(mode: "cycling", ownership: "shared"), .unlockBike),
        (HandoffSegment(mode: "walking"), HandoffSegment(mode: "driving"), .getInCar),
    ])
    func describesTheHandoff(from: HandoffSegment, to: HandoffSegment, kind: HandoffKind) {
        #expect(Handoffs.describe([from, to], from: 0)?.kind == kind)
    }

    @Test func dockingNamesTheDestinationStationAndItsFreeDocks() {
        let handoff = Handoffs.describe(
            [HandoffSegment(mode: "cycling", ownership: "shared", toStationName: "W 52 St", availableDocks: 6), HandoffSegment(mode: "walking")],
            from: 0
        )
        #expect(handoff?.station == "W 52 St")
        #expect(handoff?.docks == 6)
    }

    @Test func appearsNearTheEndOfASegmentNotBefore() {
        #expect(Handoffs.due(route, puck(300), segments, slowForSec: 0) == nil)
        let due = Handoffs.due(route, puck(470), segments, slowForSec: 0)
        #expect(due?.kind == .park && due?.nextDuration == 180 && due?.nextEnd == "Cafe")
    }

    @Test func appearsEarlyOnceADriveHasStoppedCloseToItsEnd() {
        #expect(Handoffs.due(route, puck(300, speed: 0.5), segments, slowForSec: 25)?.kind == .park)
    }

    @Test func neverForTheLastSegment() {
        #expect(Handoffs.due(route, puck(690, speed: 1), segments, slowForSec: 30) == nil)
    }

    @Test func leavesStopsToLiveTransitGuidance() {
        #expect(Handoffs.due(route, puck(470), [HandoffSegment(mode: "driving"), HandoffSegment(mode: "transit")], slowForSec: 0) == nil)
    }

    private func card(_ from: Int) -> Handoff {
        Handoff(from: from, kind: .continue, nextMode: "walking", nextDuration: 0)
    }

    @Test func showsANewlyDueHandoff() {
        let next = Handoffs.transition(shown: nil, due: card(1), settled: [])
        #expect(next.settle == nil && next.show == card(1))
    }

    @Test func keepsTheCardStillDueWithoutReadingItAgain() {
        let next = Handoffs.transition(shown: card(1), due: card(1), settled: [])
        #expect(next.settle == nil && next.show == nil)
    }

    @Test func settlesACardTheTravellerHasMovedPast() {
        let next = Handoffs.transition(shown: card(1), due: nil, settled: [])
        #expect(next.settle == 1 && next.show == nil)
    }

    @Test func settlesTheOldCardAndShowsTheNext() {
        let next = Handoffs.transition(shown: card(1), due: card(2), settled: [])
        #expect(next.settle == 1 && next.show == card(2))
    }

    @Test func doesNotBringBackAHandoffAlreadyAnswered() {
        let next = Handoffs.transition(shown: nil, due: card(1), settled: [1])
        #expect(next.settle == nil && next.show == nil)
    }

    @Test func readsTheSegmentsEndAndSharedBike() {
        var segment = F.segment("cycling", ownership: "shared", raw: ["end": .object(["label": .string("Home")])])
        segment.sharedMobilityDetails = .object(["toStationName": .string("W 52 St"), "availableDocks": .number(6)])
        #expect(HandoffSegment(segment) == HandoffSegment(mode: "cycling", ownership: "shared", duration: 0, endLabel: "Home",
                                                          toStationName: "W 52 St", availableDocks: 6))
    }
}
