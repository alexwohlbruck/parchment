import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// 20f's rules, with `vehicles.store.test.ts`'s cases.
struct VehiclesTests {
    private func vehicle(_ id: String, _ type: String, active: Bool = false, name: String? = nil, updated: Date? = nil,
                         at point: Coordinates? = nil) -> UserVehicle {
        UserVehicle(id: id, type: type, name: name, isActive: active, lastKnownLocation: point, locationUpdatedAt: updated.map(ISODate.format))
    }

    @Test func routingModes() {
        for type in ["car", "truck", "moped"] { #expect(Vehicles.routingMode(type) == .driving) }
        for type in ["bike", "e-bike", "scooter", "e-scooter"] { #expect(Vehicles.routingMode(type) == .biking) }
    }

    @Test func displayNameFallsBackToTheType() {
        #expect(Vehicles.displayName(vehicle("1", "car", name: "Blue Honda")) == "Blue Honda")
        #expect(Vehicles.displayName(vehicle("1", "e-bike")) == t("settings.vehicles.types.e-bike"))
        #expect(Vehicles.displayName(vehicle("1", "car", name: "")) == t("settings.vehicles.types.car"))
    }

    @Test func stalenessBoundaries() {
        let now = Date(timeIntervalSince1970: 1_000_000)
        func age(_ hours: Double) -> Vehicles.Staleness { Vehicles.staleness(vehicle("1", "car", updated: now.addingTimeInterval(-hours * 3600)), now: now) }
        #expect(Vehicles.staleness(vehicle("1", "car"), now: now) == .unknown)
        #expect(age(1.99) == .fresh)
        #expect(age(2) == .aging)
        #expect(age(23.9) == .aging)
        #expect(age(24) == .stale)
        #expect(age(167.9) == .stale)
        #expect(age(168) == .veryStale)
    }

    @Test func anActiveNewVehicleDeactivatesOnlyItsMode() {
        let car = vehicle("1", "car", active: true), bike = vehicle("2", "bike", active: true)
        let truck = vehicle("3", "truck", active: true)
        let next = Vehicles.deactivatingOthers([car, bike, truck], keeping: truck)
        #expect(next.map(\.isActive) == [false, true, true])
        let idle = vehicle("4", "car")
        #expect(Vehicles.deactivatingOthers([car, idle], keeping: idle).map(\.isActive) == [true, false])
    }

    @Test func settingsListDrivingFirst() {
        let list = [vehicle("b", "bike"), vehicle("c", "car"), vehicle("m", "moped"), vehicle("s", "scooter")]
        #expect(Vehicles.settingsOrder(list).map(\.id) == ["c", "m", "b", "s"])
    }

    @Test func onlyLocatedVehiclesGoToThePlanner() {
        let point = Coordinates(lat: 1, lng: 2)
        let located = Vehicles.located([vehicle("1", "car", name: "Blue", at: point), vehicle("2", "bike")])
        #expect(located.count == 1)
        #expect(located[0]["id"]?.stringValue == "1" && located[0]["name"]?.stringValue == "Blue")
        #expect(located[0]["location"]?["lat"]?.numberValue == 1 && located[0]["energyType"] == nil)
    }
}
