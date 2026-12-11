#if DEBUG
import Foundation
import ParchmentKit

/// A parked car with a location and a bike without one, for the Trackers screenshots. Nothing here is real.
enum VehiclesFixture {
    static func vehicles(now: Date) -> [UserVehicle] {
        [UserVehicle(id: "v1", type: "car", energyType: "hybrid", name: "Blue Honda", isActive: true,
                     lastKnownLocation: Coordinates(lat: 39.9533, lng: -75.1590), locationSource: "manual",
                     locationUpdatedAt: ISODate.format(now.addingTimeInterval(-25 * 60))),
         UserVehicle(id: "v2", type: "e-bike", name: nil, isActive: true, lastKnownLocation: nil, locationSource: "manual")]
    }
}
#endif
