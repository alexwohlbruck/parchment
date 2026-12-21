import Foundation
import Testing
@testable import ParchmentKit

@Suite struct RouteThinningTests {
    @Test func thinsStraightRunsAndKeepsCorners() {
        let line = (0...10).map { Coordinates(lat: 40.75, lng: -73.99 + Double($0) * 0.001) }
        let corner = line + (1...10).map { Coordinates(lat: 40.75 + Double($0) * 0.001, lng: -73.98) }
        let thinned = RouteThinning.thin(corner)
        let expected = [corner.first!, Coordinates(lat: 40.75, lng: -73.98), corner.last!]
        #expect(thinned.count == 3)
        #expect(zip(thinned, expected).allSatisfy { abs($0.lat - $1.lat) < 1e-9 && abs($0.lng - $1.lng) < 1e-9 })
    }
}
