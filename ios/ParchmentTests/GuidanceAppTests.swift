import Foundation
import Testing
@testable import Parchment

/// The app side of guidance: the permission flow's steps, the route line's colours and the resume snapshot.
struct GuidancePermissionPlanTests {
    @Test func explainsOnceThenAsksWhatIsStillUndecided() {
        #expect(GuidancePermissionPlan.steps(grant: .undecided, precise: false, explainerSeen: false) == [.explainer, .requestLocation, .requestPrecise])
        #expect(GuidancePermissionPlan.steps(grant: .undecided, precise: false, explainerSeen: true) == [.requestLocation, .requestPrecise])
        #expect(GuidancePermissionPlan.steps(grant: .whenInUse, precise: true, explainerSeen: false) == [.explainer])
        #expect(GuidancePermissionPlan.steps(grant: .whenInUse, precise: true, explainerSeen: true).isEmpty)
        #expect(GuidancePermissionPlan.steps(grant: .whenInUse, precise: false, explainerSeen: true) == [.requestPrecise])
        #expect(GuidancePermissionPlan.steps(grant: .always, precise: true, explainerSeen: true).isEmpty)
        #expect(GuidancePermissionPlan.steps(grant: .denied, precise: true, explainerSeen: false) == [.explainer])
        #expect(GuidancePermissionPlan.steps(grant: .denied, precise: true, explainerSeen: true).isEmpty)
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
