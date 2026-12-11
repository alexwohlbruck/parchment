@testable import Parchment
import Testing

struct TripStripBadgeTests {
    @Test func sitsAtBoardingWhenTheMarkerIsElsewhere() {
        #expect(TripStrip.badgeLeading(rideStart: 10, rideEnd: 200, width: 36, marker: nil) == 10)
        #expect(TripStrip.badgeLeading(rideStart: 10, rideEnd: 200, width: 36, marker: 120) == 10)
    }

    @Test func slidesPastTheMarkerRidingIt() {
        let leading = TripStrip.badgeLeading(rideStart: 10, rideEnd: 200, width: 36, marker: 20)
        #expect(leading == 20 + TripStrip.markerClearance)
    }

    @Test func hidesWhenTheRideIsTooShortForEitherSide() {
        #expect(TripStrip.badgeLeading(rideStart: 10, rideEnd: 40, width: 36, marker: 25) == nil)
    }
}
