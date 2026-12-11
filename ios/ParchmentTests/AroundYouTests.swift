import Foundation
@testable import ParchmentKit
import Testing

struct AroundYouTests {
    private let center = Coordinates(lat: 40.7527, lng: -73.9772)

    @Test func theCentreIsTheMiddleAndEastIsRightNorthIsUp() {
        let frame = MapFrame(center: center, zoom: 14, width: 364, height: 170)
        let middle = frame.position(center)
        #expect(abs(middle.x - 0.5) < 1e-9 && abs(middle.y - 0.5) < 1e-9)
        let east = frame.position(Coordinates(lat: center.lat, lng: center.lng + 0.005))
        let north = frame.position(Coordinates(lat: center.lat + 0.005, lng: center.lng))
        #expect(east.x > 0.5 && abs(east.y - 0.5) < 1e-9)
        #expect(north.y < 0.5)
    }

    @Test func aDegreeOfLongitudeIsAWorldWidthOver360() {
        let frame = MapFrame(center: Coordinates(lat: 0, lng: 0), zoom: 0, width: 512, height: 512)
        #expect(abs(frame.position(Coordinates(lat: 0, lng: 90)).x - 0.75) < 1e-9)
        #expect(!frame.contains(Coordinates(lat: 0, lng: 179)))
        #expect(frame.contains(Coordinates(lat: 0, lng: 10)))
    }

    @Test func drawnAgainOnceMovedOrOld() {
        let now = Date(timeIntervalSince1970: 1_796_860_800)
        let snapshot = MapSnapshot(file: "m.png", frame: MapFrame(center: center, zoom: 14, width: 170, height: 170), drawnAt: now, attribution: "© OpenStreetMap")
        #expect(!AroundYou.needsRedraw(snapshot, here: center, now: now.addingTimeInterval(60)))
        #expect(AroundYou.needsRedraw(snapshot, here: Coordinates(lat: center.lat + 0.005, lng: center.lng), now: now))
        #expect(AroundYou.needsRedraw(snapshot, here: center, now: now.addingTimeInterval(7 * 3600)))
        #expect(AroundYou.needsRedraw(nil, here: center, now: now))
    }

    @Test func drawnAgainWhenTheImageCarriesTheEngineAttribution() {
        let now = Date(timeIntervalSince1970: 1_796_860_800)
        let snapshot = MapSnapshot(file: "m.png", frame: MapFrame(center: center, zoom: 14, width: 170, height: 170), drawnAt: now)
        #expect(AroundYou.needsRedraw(snapshot, here: center, now: now.addingTimeInterval(60)))
    }
}
