import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

@MainActor
struct WatchMarkedLocationsTests {
    @Test func markedLocationsAreOnlySavedToAnEncryptedCollection() {
        #expect(WatchMarkedLocations.scheme == .userE2ee)
    }

    @Test func theSavedPointCarriesOnlyWhereItIs() {
        let point = WatchMarkedLocations.point(MarkedLocation(id: "m1", lat: 35.21, lng: -80.84, elevation: 230, createdAt: 1))
        #expect(point.lat == 35.21 && point.lng == -80.84)
        #expect(point.address == nil && point.externalIds.isEmpty && point.frequentType == nil)
        #expect(point.icon == "flag")
    }
}
