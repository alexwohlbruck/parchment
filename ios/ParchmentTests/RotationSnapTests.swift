@testable import Parchment
@testable import ParchmentKit
import CoreGraphics
import Testing

struct RotationSnapTests {
    private let manhattan = GriddedCity(name: "New York (Manhattan), NY", center: Coordinates(lat: 40.7831, lng: -73.9712), bearing: 29, radiusKm: 10)
    private let nowhere = Coordinates(lat: -60, lng: -150)

    @Test func angularDistanceTakesTheShortWayRound() {
        #expect(GridOrientation.angularDistance(29, 29) == 0)
        #expect(GridOrientation.angularDistance(350, 10) == 20)
        #expect(GridOrientation.angularDistance(10, 350) == 20)
        #expect(GridOrientation.angularDistance(0, 180) == 180)
        #expect(GridOrientation.angularDistance(-10, 350) == 0)
        #expect(GridOrientation.angularDistance(389, 29) == 0)
    }

    @Test func northUpKeepsTheUprightOrientation() {
        #expect(GridOrientation.orientations(29, mode: .northUp) == [29])
        #expect(GridOrientation.orientations(70, mode: .northUp) == [340])
        #expect(GridOrientation.orientations(119, mode: .northUp) == [29])
        #expect(GridOrientation.orientations(315, mode: .northUp).sorted() == [45, 315])
    }

    @Test func allKeepsFourTurnsAndOffNone() {
        #expect(GridOrientation.orientations(29, mode: .all) == [29, 119, 209, 299])
        #expect(GridOrientation.orientations(29, mode: .off) == [])
    }

    @Test func findsTheCityAroundAPoint() {
        let barcelona = GriddedCity(name: "Barcelona (Eixample), Spain", center: Coordinates(lat: 41.3917, lng: 2.1649), bearing: 45, radiusKm: 2.5)
        let cities = [manhattan, barcelona]
        #expect(GridOrientation.city(at: Coordinates(lat: 40.758, lng: -73.985), in: cities) == manhattan)
        #expect(GridOrientation.city(at: Coordinates(lat: 41.3874, lng: 2.1686), in: cities) == barcelona)
        #expect(GridOrientation.city(at: Coordinates(lat: 48.8566, lng: 2.3522), in: cities) == nil)
    }

    @Test func theExportedCitiesMatchTheWeb() {
        let cities = BasemapStyleService.shared.griddedCities()
        #expect(GridOrientation.city(at: Coordinates(lat: 40.758, lng: -73.985), in: cities)?.bearing == 29)
        #expect(GridOrientation.city(at: Coordinates(lat: 41.3874, lng: 2.1686), in: cities)?.name.contains("Barcelona") == true)
        #expect(GridOrientation.city(at: Coordinates(lat: -34.6037, lng: -58.3816), in: cities)?.name.contains("Buenos Aires") == true)
        #expect(GridOrientation.city(at: Coordinates(lat: 48.8566, lng: 2.3522), in: cities) == nil)
        #expect(GridOrientation.city(at: Coordinates(lat: 35.6895, lng: 139.6917), in: cities) == nil)
    }

    @Test func snapsNearNorthAndLeavesFarBearings() {
        func at(_ bearing: Double) -> Double? {
            RotationSnap.bearing(bearing, center: nowhere, northUpSnap: true, gridSnapMode: .off, cities: [manhattan])
        }
        #expect(at(5) == 0)
        #expect(at(-6.5) == 0)
        #expect(at(8) == nil)
        #expect(at(0.05) == nil)
        #expect(RotationSnap.bearing(1, center: nowhere, northUpSnap: false, gridSnapMode: .off, cities: [manhattan]) == nil)
    }

    @Test func overAGriddedCityTheNearerOfGridAndNorthWins() {
        let center = manhattan.center
        #expect(RotationSnap.bearing(31, center: center, northUpSnap: true, gridSnapMode: .all, cities: [manhattan]) == 29)
        #expect(RotationSnap.bearing(2, center: center, northUpSnap: true, gridSnapMode: .all, cities: [manhattan]) == 0)
        #expect(RotationSnap.bearing(31, center: center, northUpSnap: true, gridSnapMode: .off, cities: [manhattan]) == nil)
        #expect(RotationSnap.bearing(121, center: center, northUpSnap: true, gridSnapMode: .northUp, cities: [manhattan]) == nil)
    }

    @Test func aHairWestOfNorthIsNorthUp() {
        #expect(!MapCamera.isRotatedOrPitched(bearing: 359.8, pitch: 0.3))
        #expect(MapCamera.isRotatedOrPitched(bearing: 358, pitch: 0))
        #expect(MapCamera.isRotatedOrPitched(bearing: 0, pitch: 1))
        #expect(MapCamera.settledBearing(359.8) == 0)
        #expect(MapCamera.settledBearing(12) == 12)
        #expect(MapCamera.settledPitch(0.2) == 0)
    }

    @Test func dragsWestOfNorthReachTheEngineAsPositiveHeadings() {
        let westward = PointerDrag.orientation(.rotate, from: (0, 0), translation: CGPoint(x: -20, y: 0))
        #expect(MapCamera.engineHeading(westward.bearing) == 350)
        #expect(MapCamera.engineHeading(-370) == 350)
        #expect(MapCamera.engineHeading(370) == 10)
        #expect(MapCamera.engineHeading(360) == 0)
        #expect(MapCamera.engineHeading(42) == 42)
    }
}
