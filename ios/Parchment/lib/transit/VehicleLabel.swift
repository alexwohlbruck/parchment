import Foundation
import ParchmentKit

/// How a live vehicle reads aloud and in the picker: "Blue · train" and "Updated 3m ago".
nonisolated enum VehicleLabel {
    /// From when the feed last placed it.
    static func updated(_ vehicle: TransitVehiclePosition, now: Date) -> String? {
        guard let at = vehicle.timestampMs else { return nil }
        let seconds = max(0, now.timeIntervalSince1970 - at / 1000)
        let ago = seconds < 60 ? t("general.timeAgo.justNow")
            : seconds < 3600 ? t("general.timeAgo.minutesAgo", ["n": Int(seconds / 60)])
            : t("general.timeAgo.hoursAgo", ["n": Int(seconds / 3600)])
        return t("place.transit.updatedAgo", ["ago": ago])
    }

    static func spoken(_ vehicle: TransitVehiclePosition, now: Date) -> String {
        let mode = t("place.transit.vehicleType.\(RouteType.key(RouteType.Value(gtfs: vehicle.routeType)))", count: 1)
        let name = [vehicle.routeShortName?.nilIfEmpty, mode].compactMap { $0 }.joined(separator: " · ")
        return [name, updated(vehicle, now: now)].compactMap { $0 }.joined(separator: ", ")
    }
}
