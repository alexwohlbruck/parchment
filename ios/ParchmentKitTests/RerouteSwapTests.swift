import Foundation
import Testing
@testable import ParchmentKit

struct RerouteSwapTests {
    private let northThenEast = GuidanceFixtures.polyline([(0, 400), (90, 600)])
    private let eastThenNorth = GuidanceFixtures.polyline([(90, 600), (0, 400)])

    private func swaps(_ local: [Coordinates], _ localSeconds: Double, _ server: [Coordinates], _ serverSeconds: Double,
                       rejoined: Bool = true) -> Bool {
        RerouteSwap.shouldSwap(local: ComparedRoute(geometry: local, seconds: localSeconds),
                               server: ComparedRoute(geometry: server, seconds: serverSeconds), localRejoined: rejoined)
    }

    @Test func theSameWayBackKeepsTheLocalRoute() {
        #expect(!swaps(northThenEast, 120, Array(northThenEast.dropFirst(3)), 110))
    }

    @Test func anotherWayBackReplacesIt() {
        #expect(swaps(northThenEast, 120, eastThenNorth, 125))
    }

    @Test func aClearlyFasterRouteReplacesItEvenAlongTheSameStreets() {
        #expect(swaps(northThenEast, 600, northThenEast, 500))
        #expect(!swaps(northThenEast, 600, northThenEast, 560))
    }

    @Test func aLocalRouteThatNeverRejoinedAlwaysGivesWay() {
        #expect(swaps(northThenEast, 120, northThenEast, 120, rejoined: false))
    }

    @Test func sharedFractionCountsSamplesNearTheOtherLine() {
        #expect(RerouteSwap.shared(northThenEast, with: northThenEast) == 1)
        #expect(RerouteSwap.shared(northThenEast, with: eastThenNorth) < 0.2)
    }
}
