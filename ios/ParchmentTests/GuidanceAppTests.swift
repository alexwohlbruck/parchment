import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The app side of guidance: the permission flow's steps, the route line's colours and the resume snapshot.
struct GuidancePermissionPlanTests {
    @Test func asksOnlyWhatIsStillUndecided() {
        #expect(GuidancePermissionPlan.steps(grant: .undecided, precise: false) == [.requestLocation, .requestPrecise])
        #expect(GuidancePermissionPlan.steps(grant: .whenInUse, precise: true).isEmpty)
        #expect(GuidancePermissionPlan.steps(grant: .whenInUse, precise: false) == [.requestPrecise])
        #expect(GuidancePermissionPlan.steps(grant: .always, precise: true).isEmpty)
        #expect(GuidancePermissionPlan.steps(grant: .denied, precise: true).isEmpty)
    }

    @Test func startsOnlyWithAPreciseGrant() {
        #expect(GuidancePermissionPlan.outcome(grant: .whenInUse, precise: true) == .start)
        #expect(GuidancePermissionPlan.outcome(grant: .always, precise: true) == .start)
        #expect(GuidancePermissionPlan.outcome(grant: .whenInUse, precise: false) == .approximate)
        #expect(GuidancePermissionPlan.outcome(grant: .denied, precise: true) == .denied)
        #expect(GuidancePermissionPlan.outcome(grant: .undecided, precise: false) == .denied)
    }
}

struct GuidanceRouteDrawingTests {
    private func drawing(spans: [Double], travelled: Double) -> GuidanceRouteDrawing {
        var drawing = GuidanceRouteDrawing(route: NavRoute([]), travelledMeters: 0)
        drawing.length = 1
        drawing.spans = spans.enumerated().map { .init(start: $0.element, color: "c\($0.offset)", caseColor: "k\($0.offset)") }
        drawing.travelled = travelled
        return drawing
    }

    @Test func greysTheTravelledPartThenColoursEachSegment() {
        let stops = drawing(spans: [0, 0.5], travelled: 0.2).stops(useCase: false)
        #expect(stops.first == GuidanceRouteDrawing.travelledColor)
        #expect(stops.stops == [0.2: "c0", 0.5: "c1"])
        #expect(drawing(spans: [0, 0.5], travelled: 0.7).stops(useCase: true).stops == [0.7: "k1"])
    }

    @Test func alwaysHasAStopForTheStepExpression() {
        let stops = drawing(spans: [0], travelled: 0).stops(useCase: false)
        #expect(stops.first == "c0")
        #expect(stops.stops == [1: "c0"])
    }

    @Test func leavesTheStretchesLaidOverDecksTransparent() {
        let hidden = [DeckLift.Span(start: 0.3, end: 0.4)]
        let stops = drawing(spans: [0, 0.5], travelled: 0.2).stops(useCase: false, hidden: hidden)
        #expect(stops.stops == [0.2: "c0", 0.3: GuidanceRouteDrawing.hiddenColor, 0.4: "c0", 0.5: "c1"])
    }
}

struct NextRoadTests {
    @Test func namesTheDestinationNotTheArrivalWhileOnTheWay() {
        let geometry = GuidanceFixtures.polyline([(270, 700)])
        let route = NavRoute([NavSegmentInput(mode: "driving", geometry: geometry, instructions: [
            GuidanceFixtures.instruction("start", geometry[0], text: "Head west", streetName: "Freedom Drive"),
            GuidanceFixtures.instruction("destination", geometry.last!, text: "You have arrived"),
        ])])
        let arrival = route.steps[1]
        #expect(GuidanceText.nextRoad(route, arrival, s: 0, destination: "Stadium") == "Stadium")
        let rich = RichInstruction(action: .arrive(side: nil, home: false), maneuver: .arrive)
        #expect(GuidanceText.nextRoad(route, arrival, s: 0, rich: rich, destination: "Stadium") == "Stadium")
    }
}

struct GuidanceSnapshotTests {
    @Test @MainActor func offersToResumeOnlyWithinHalfAnHour() throws {
        let defaults = try #require(UserDefaults(suiteName: "guidance-snapshot-\(UUID())"))
        let start = Date(timeIntervalSince1970: 1_800_000_000)
        let trip = TripOption(id: "t", mode: "driving", vehicleType: "car", totalDuration: 60, totalDistance: 100, segments: [],
                              startTime: start, endTime: start, isRecommended: true, rank: 1)
        let session = GuidanceStore.Session(trip: trip, legIndex: 0, segments: [], route: NavRoute([]), startedAt: start, destination: "Stadium")
        GuidanceSnapshot.write(session, defaults: defaults)
        let written = try #require(GuidanceSnapshot.resumable(defaults: defaults))
        #expect(written.destination == "Stadium")
        #expect(GuidanceSnapshot.resumable(now: written.writtenAt.addingTimeInterval(31 * 60), defaults: defaults) == nil)
        GuidanceSnapshot.clear(defaults: defaults)
        #expect(GuidanceSnapshot.resumable(defaults: defaults) == nil)
    }
}

/// The web's `deck-lift.test.ts`.
struct DeckLiftTests {
    @Test func aHeightShowsUpTheScreenByTheSineOfThePitch() {
        #expect(DeckLift.pixels(10, metresPerPoint: 0.5, pitch: 0) == 0)
        #expect(abs(DeckLift.pixels(10, metresPerPoint: 0.5, pitch: 90) - 20) < 1e-9)
        #expect(DeckLift.pixels(0, metresPerPoint: 0.5, pitch: 60) == 0)
    }

    private let route = NavRoute([NavSegmentInput(mode: "driving", geometry: GuidanceFixtures.polyline([(0, 200)]))])
    private var start: Double { route.points[0].lat }
    private func metresNorth(_ lat: Double) -> Double { (lat - start) * 110_540 }

    /// A deck 12 m over 20 m ground between 50 and 120 m along, heading north.
    private func deckAt(_ p: Coordinates, _ bearing: Double) -> Double? {
        (50...120).contains(metresNorth(p.lat)) && abs(bearing) < 1 ? 32 : nil
    }

    @Test func liftsTheRouteWhereItRunsOnTheDeckNowhereElse() {
        let profile = DeckLift.profile(route, deckAt: deckAt, groundAt: { _ in 20 })
        #expect(DeckLift.lift(profile, at: 20) == 0)
        #expect(abs(DeckLift.lift(profile, at: 80) - 12) < 0.01)
        #expect(DeckLift.lift(profile, at: 180) == 0)
    }

    @Test func aRouteThatReportsNoBridgeThereStaysUnderTheDeck() {
        let under = NavRoute([NavSegmentInput(mode: "driving", geometry: GuidanceFixtures.polyline([(0, 200)]),
                                              edgeSegments: [NavEdge(startDistance: 0, endDistance: 200, roadEnvironment: "road")])])
        #expect(DeckLift.lift(DeckLift.profile(under, deckAt: deckAt, groundAt: { _ in 20 }), at: 80) == 0)
    }

    @Test func onlyDecksRunningWithTheRouteCount() {
        let across = DeckLift.profile(route, deckAt: { _, bearing in abs(bearing - 90) < 1 ? 40 : nil }, groundAt: { _ in 20 })
        #expect(DeckLift.lift(across, at: 80) == 0)
    }

    @Test func spansTheReportedBridgesPaddedForTheirEndsAndAllOfASilentSegment() {
        let drive = GuidanceFixtures.polyline([(0, 100)])
        let route = NavRoute([
            NavSegmentInput(mode: "driving", geometry: drive, edgeSegments: [
                NavEdge(startDistance: 0, endDistance: 40, roadEnvironment: "road"),
                NavEdge(startDistance: 40, endDistance: 70, roadEnvironment: "bridge"),
                NavEdge(startDistance: 70, endDistance: 100, roadEnvironment: "road"),
            ]),
            NavSegmentInput(mode: "walking", geometry: GuidanceFixtures.polyline([(0, 100)], from: drive.last!)),
        ])
        let spans = DeckLift.bridgeSpans(route)
        #expect(spans.count == 2)
        #expect(abs(spans[0].start - 20) < 1 && abs(spans[0].end - 90) < 1)
        #expect(abs(spans[1].start - 100) < 1 && abs(spans[1].end - 200) < 1)
    }
}

struct GuidancePeekTests {
    @Test func thePeekHugsTheSummary() {
        let panels = GuidancePanels()
        panels.fitPeek(summaryHeight: 60.67)
        #expect(panels.peek == 86)
        #expect(panels.detent == .height(86))
    }

    @Test func aTallerSummaryGrowsThePeek() {
        let panels = GuidancePanels()
        panels.fitPeek(summaryHeight: 60)
        panels.fitPeek(summaryHeight: 110)
        #expect(panels.peek == 135)
    }

    @Test func theDashCardHugsTheSameSummary() {
        let panels = GuidancePanels()
        panels.fitPeek(summaryHeight: 60.67)
        #expect(panels.dashPeek == 85)
    }

    @Test func refittingKeepsAnOpenPanelOpen() {
        let panels = GuidancePanels()
        panels.open(.steps)
        panels.fitPeek(summaryHeight: 110)
        #expect(panels.detent == .medium)
        panels.close()
        #expect(panels.detent == .height(panels.peek))
    }
}

struct GuidanceElevationTests {
    @Test func placesRideHeightsAfterApproach() throws {
        let first = NavSegmentInput(mode: "walking", geometry: [CorridorFixture.at(0, 0), CorridorFixture.at(0, 100)])
        var ride = NavSegmentInput(mode: "transit", geometry: [CorridorFixture.at(0, 100), CorridorFixture.at(0, 200)])
        ride.structures = [.object([
            "kind": .string("bridge"), "startDistance": .number(10), "endDistance": .number(60),
            "profile": .array([.array([.number(10), .number(40), .number(5)]), .array([.number(60), .number(45), .number(9)])]),
        ])]
        let route = NavRoute([first, ride])
        let drawing = GuidanceRouteDrawing(route: route, travelledMeters: 0)
        let bridge = try #require(drawing.structures.first)
        let start = try #require(bridge["startDistance"]?.numberValue)
        #expect(abs(start - 110) < 0.2)
        #expect(bridge["profile"]?.arrayValue?.first == .array([.number(start), .number(40), .number(5)]))
        #expect(ride.structures.first?["startDistance"] == .number(10))
    }
}
