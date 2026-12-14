import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct StreetViewRulesTests {
    private let origin = Coordinates(lat: 35.2271, lng: -80.8431)

    /// A point `metres` from the origin along `bearing`.
    private func point(_ metres: Double, _ bearing: Double) -> Coordinates {
        let r = metres / 6_371_008.8, b = bearing * .pi / 180, lat = origin.lat * .pi / 180, lng = origin.lng * .pi / 180
        let lat2 = asin(sin(lat) * cos(r) + cos(lat) * sin(r) * cos(b))
        let lng2 = lng + atan2(sin(b) * sin(r) * cos(lat), cos(r) - sin(lat) * sin(lat2))
        return Coordinates(lat: lat2 * 180 / .pi, lng: lng2 * 180 / .pi)
    }

    @Test func firstFacingTurnsAPanoramaToItsTarget() {
        let east = point(40, 90)
        #expect(abs(StreetViewRules.firstHeading(position: origin, target: east, isPano: true, imageHeading: 200) - 90) < 0.1)
        #expect(StreetViewRules.firstHeading(position: origin, target: east, isPano: false, imageHeading: 200) == 200)
        #expect(StreetViewRules.firstHeading(position: origin, target: nil, isPano: true, imageHeading: 200) == 200)
        let northwest = point(40, 315)
        #expect(abs(StreetViewRules.firstHeading(position: origin, target: northwest, isPano: true, imageHeading: 0) - 315) < 0.1)
    }

    @Test func angleDeltaWrapsAround() {
        #expect(StreetViewRules.angleDelta(350, 10) == 20)
        #expect(StreetViewRules.angleDelta(10, 350) == -20)
        #expect(StreetViewRules.angleDelta(0, 180) == 180)
        #expect(StreetViewRules.angleDelta(0, -180) == 180)
    }

    @Test func tapMovesToTheNearestImageInItsSector() {
        let candidates = [
            StreetNeighbour(id: "ahead-far", position: point(20, 2)),
            StreetNeighbour(id: "ahead-near", position: point(8, 350)),
            StreetNeighbour(id: "beside", position: point(5, 60)),
            StreetNeighbour(id: "underfoot", position: point(0.5, 0)),
            StreetNeighbour(id: "here", position: point(6, 0)),
        ]
        #expect(StreetViewRules.move(from: origin, tapHeading: 0, tapPitch: -20, candidates: candidates, current: "here") == "ahead-near")
        #expect(StreetViewRules.move(from: origin, tapHeading: 60, tapPitch: -20, candidates: candidates, current: "here") == "beside")
        #expect(StreetViewRules.move(from: origin, tapHeading: 180, tapPitch: -20, candidates: candidates, current: "here") == nil)
        #expect(StreetViewRules.move(from: origin, tapHeading: 0, tapPitch: 10, candidates: candidates, current: "here") == nil)
    }

    @Test func moveSectorsListThePointsWithSomewhereToGo() {
        let candidates = [StreetNeighbour(id: "n", position: point(10, 0)), StreetNeighbour(id: "e", position: point(10, 92)),
                          StreetNeighbour(id: "e2", position: point(14, 88))]
        #expect(StreetViewRules.moveSectors(from: origin, candidates: candidates, current: "x") == [.north, .east])
    }

    @Test func coverageTurnsOnOnlyWhenNoneShows() {
        #expect(StreetViewRules.autoEnables(coverageVisible: false))
        #expect(!StreetViewRules.autoEnables(coverageVisible: true))
    }

    @Test func controlFollowsItsSetting() {
        #expect(!StreetViewRules.controlShown(.always, hasLayer: false, coverageVisible: true))
        #expect(StreetViewRules.controlShown(.always, hasLayer: true, coverageVisible: false))
        #expect(!StreetViewRules.controlShown(.never, hasLayer: true, coverageVisible: true))
        #expect(StreetViewRules.controlShown(.whileActive, hasLayer: true, coverageVisible: true))
        #expect(!StreetViewRules.controlShown(.whileActive, hasLayer: true, coverageVisible: false))
        #expect(StreetViewRules.defaultControl(width: 390) == .whileActive)
        #expect(StreetViewRules.defaultControl(width: 820) == .always)
    }

    @Test func previewsAreKeyedToFiveDecimals() {
        #expect(StreetViewRules.previewKey(Coordinates(lat: 35.227123, lng: -80.843149)) == "35.22712,-80.84315")
    }

    @Test func lruDropsTheLeastRecentlyUsed() {
        var map = LRUMap<String, Int>(capacity: 2)
        map.set("a", 1)
        map.set("b", 2)
        _ = map.get("a")
        map.set("c", 3)
        #expect(map.get("a") == 1)
        #expect(map.get("b") == nil)
        #expect(map.get("c") == 3)
    }

    @Test func pegmanConeOnScreen() {
        #expect(abs(PegmanShape.radiusMeters - 63.71) < 0.01)
        #expect(abs(PegmanShape.radiusPoints(metresPerPoint: 0.5) - 127.42) < 0.01)
        #expect(PegmanShape.radiusPoints(metresPerPoint: 0) == 0)
        #expect(PegmanShape.screenAngle(bearing: 90, mapBearing: 0) == 90)
        #expect(PegmanShape.screenAngle(bearing: 10, mapBearing: 350) == 20)
        #expect(PegmanShape.screenAngle(bearing: 0, mapBearing: 90) == -90)
    }

    @Test func openingFramesTheMapAtStreetLevelAndSteppingKeepsTheZoom() {
        #expect(StreetViewRules.streetLevelZoom == 17)
        #expect(StreetViewRules.mapZoom(current: 3, opening: true) == 17)
        #expect(StreetViewRules.mapZoom(current: 18.5, opening: true) == 18.5)
        #expect(StreetViewRules.mapZoom(current: 15, opening: false) == 15)
    }
}
