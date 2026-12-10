import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct GuidanceActivityProgressTests {
    private func step(_ index: Int, at distance: Double) -> NavStep {
        NavStep(index: index, segmentIndex: 0, startDistance: distance, instruction: NavInstruction(type: "turn", coordinate: Coordinates(lat: 0, lng: 0)))
    }

    private func segment(stops: Int = 4) -> TransitSegmentInput {
        var input = TransitSegmentInput(mode: "transit")
        input.lineName = "A"
        input.lineColor = "0062CF"
        input.routeType = "1"
        input.departureStop = TransitStopInput(name: "14 St")
        input.arrivalStop = TransitStopInput(name: "Jay St")
        input.intermediateStops = (0..<stops).map { TransitStopInput(name: "S\($0)") }
        return input
    }

    @Test func routeProgressRoundsToWholePercents() {
        #expect(GuidanceActivityProgress.route(travelled: 334, length: 1000) == 0.33)
        #expect(GuidanceActivityProgress.route(travelled: 1200, length: 1000) == 1)
        #expect(GuidanceActivityProgress.route(travelled: 10, length: 0) == nil)
    }

    @Test func stepProgressFillsTowardTheTurnInFivePercentSteps() {
        let steps = [step(0, at: 0), step(1, at: 400), step(2, at: 600)]
        #expect(GuidanceActivityProgress.step(distanceToNext: 100, next: steps[2], steps: steps) == 0.5)
        #expect(GuidanceActivityProgress.step(distanceToNext: 390, next: steps[1], steps: steps) == 0.05)
        #expect(GuidanceActivityProgress.step(distanceToNext: nil, next: steps[1], steps: steps) == nil)
    }

    @Test func waitingCarriesTheDepartureAndTheRide() throws {
        let state = try #require(GuidanceActivityProgress.transit(.wait(TransitBoarding(segmentIndex: 1, stop: "14 St", departureMs: 1_000_000)),
                                                                  segment: segment(), afterRide: false))
        #expect(state.stage == .waiting)
        #expect(state.line == ActivityLine(name: "A", color: "0062CF", mode: "1"))
        #expect(state.departure == Date(timeIntervalSince1970: 1000))
        #expect(state.stopsTotal == 5)
        #expect(state.alightStop == "Jay St")
    }

    @Test func aWalkToAStopAfterARideIsATransfer() {
        let boarding = TransitBoarding(segmentIndex: 3, stop: "Canal St", departureMs: 0)
        #expect(GuidanceActivityProgress.transit(.toStop(boarding), segment: segment(), afterRide: true)?.stage == .transfer)
        #expect(GuidanceActivityProgress.transit(.toStop(boarding), segment: segment(), afterRide: false)?.stage == .walkToStop)
    }

    @Test func ridingCountsStopsAndGetsOffAtTheStop() {
        let ride = TransitRide(segmentIndex: 1, stopsLeft: 2, passed: 3, nextStop: "S3", alight: "Jay St", remaining: 300, alighting: false)
        let riding = GuidanceActivityProgress.transit(.riding(ride), segment: segment(), afterRide: false)
        #expect(riding?.stage == .riding)
        #expect(riding?.stopsPassed == 3)
        var alighting = ride
        alighting.alighting = true
        #expect(GuidanceActivityProgress.transit(.riding(alighting), segment: segment(), afterRide: false)?.stage == .getOff)
    }

    @Test func noCardStateWithoutALine() {
        var unnamed = segment()
        unnamed.lineName = nil
        #expect(GuidanceActivityProgress.transit(.wait(TransitBoarding(segmentIndex: 0, stop: "", departureMs: 0)), segment: unnamed, afterRide: false) == nil)
        #expect(GuidanceActivityProgress.transit(.missedStop(segmentIndex: 0, alight: "X"), segment: segment(), afterRide: false) == nil)
    }
}
