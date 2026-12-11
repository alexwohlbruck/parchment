import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// Port of `route-tiles.test.ts`, plus when the next burst is due (21f).
struct RouteTilesTests {
    private func eastward(_ km: Double) -> MeasuredLine {
        let lat = 35.2271, lng = -80.8431
        let perKm = 1 / (111.32 * cos(lat * .pi / 180))
        return MeasuredLine(points: [Coordinates(lat: lat, lng: lng), Coordinates(lat: lat, lng: lng + km * perKm)], cumulative: [0, km * 1000],
                            length: km * 1000)
    }

    @Test func listsEachTileOnceInTravelOrder() {
        let route = eastward(10)
        let tiles = RouteTiles.tiles(route, from: 0, to: 10_000, z: 14, reach: 0)
        let first = TileMath.lngToTileX(route.points[0].lng, 14), last = TileMath.lngToTileX(route.points[1].lng, 14)
        #expect(tiles.map(\.x) == Array(first...last))
        #expect(Set(tiles.map(\.y)) == [TileMath.latToTileY(35.2271, 14)])
    }

    @Test func coversOnlyTheStretchAskedFor() {
        let route = eastward(10)
        #expect(RouteTiles.tiles(route, from: 0, to: 2000, z: 14, reach: 0).count < RouteTiles.tiles(route, from: 0, to: 10_000, z: 14, reach: 0).count)
        #expect(RouteTiles.tiles(route, from: 50_000, to: 60_000, z: 14, reach: 0).count == 1)
    }

    @Test func takesInTilesWithinReach() {
        let rows = { (reach: Double) in Set(RouteTiles.tiles(self.eastward(1), from: 0, to: 1000, z: 16, reach: reach).map(\.y)).count }
        #expect(rows(0) == 1)
        #expect(rows(600) > 1)
    }

    @Test func burstsAgainOnceHalfwayThroughTheFetchedStretch() {
        let ahead = RouteTiles.ahead("walking")
        #expect(ahead == 1200)
        #expect(RouteTiles.isDue(s: 0, ahead: ahead, coveredTo: -.infinity))
        #expect(!RouteTiles.isDue(s: 500, ahead: ahead, coveredTo: 1200))
        #expect(RouteTiles.isDue(s: 600, ahead: ahead, coveredTo: 1200))
        #expect(RouteTiles.ahead("biking") == 3000)
        #expect(RouteTiles.ahead("driving") == 8000)
    }
}
