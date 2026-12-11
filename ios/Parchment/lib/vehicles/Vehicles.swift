import Foundation
import ParchmentKit

/// `vehicles.store.ts`'s rules and `travel-mode-icons.ts`'s glyphs for the user's vehicles (20f).
nonisolated enum Vehicles {
    static let types = ["car", "truck", "moped", "bike", "e-bike", "scooter", "e-scooter"]
    static let energyTypes = ["gas", "diesel", "electric", "hybrid"]
    static let fuelled: Set<String> = ["car", "truck", "moped"]

    enum RoutingMode: String, Sendable { case driving, biking }

    enum Staleness: Equatable, Sendable {
        case unknown, fresh, aging, stale, veryStale

        /// Lists treat aging as fresh.
        var isRecent: Bool { self == .fresh || self == .aging }
    }

    static func routingMode(_ type: String) -> RoutingMode {
        ["car", "truck", "moped"].contains(type) ? .driving : .biking
    }

    static func typeLabel(_ type: String) -> String { t("settings.vehicles.types.\(type)") }

    static func displayName(_ vehicle: UserVehicle) -> String {
        vehicle.name?.nilIfEmpty ?? typeLabel(vehicle.type)
    }

    /// Under 2 h fresh, a day aging, a week stale.
    static func staleness(_ vehicle: UserVehicle, now: Date = .now) -> Staleness {
        guard let updated = vehicle.locationUpdatedAt.flatMap(ISODate.parse) else { return .unknown }
        let hours = now.timeIntervalSince(updated) / 3600
        if hours < 2 { return .fresh }
        if hours < 24 { return .aging }
        if hours < 168 { return .stale }
        return .veryStale
    }

    /// Lucide's `CarFront` for cars and `Truck` for trucks; every two-wheeler is `Bike`.
    static func icon(_ type: String) -> String {
        switch type {
        case "truck": "Truck"
        case "car": "CarFront"
        default: "Bike"
        }
    }

    /// `locatedVehicles`: the vehicles with a known position, as the planner takes them.
    static func located(_ vehicles: [UserVehicle]) -> [JSONValue] {
        vehicles.compactMap { vehicle in
            guard let point = vehicle.lastKnownLocation else { return nil }
            var fields: [String: JSONValue] = ["id": .string(vehicle.id), "type": .string(vehicle.type),
                                               "location": ["lat": .number(point.lat), "lng": .number(point.lng)]]
            if let energy = vehicle.energyType { fields["energyType"] = .string(energy) }
            if let name = vehicle.name { fields["name"] = .string(name) }
            return .object(fields)
        }
    }

    /// Driving first, then biking, each in the order given.
    static func settingsOrder(_ vehicles: [UserVehicle]) -> [UserVehicle] {
        vehicles.filter { routingMode($0.type) == .driving } + vehicles.filter { routingMode($0.type) == .biking }
    }

    /// After the server made a new vehicle active, the others of its mode stop being active.
    static func deactivatingOthers(_ vehicles: [UserVehicle], keeping vehicle: UserVehicle) -> [UserVehicle] {
        guard vehicle.isActive else { return vehicles }
        let mode = routingMode(vehicle.type)
        return vehicles.map { other in
            var other = other
            if other.id != vehicle.id, routingMode(other.type) == mode { other.isActive = false }
            return other
        }
    }

    /// `settings.vehicles.location.*`: not set, set, or updated with the short time ago.
    static func locationLabel(_ vehicle: UserVehicle, now: Date = .now) -> String {
        guard vehicle.lastKnownLocation != nil else { return t("settings.vehicles.location.notSet") }
        guard let updated = vehicle.locationUpdatedAt.flatMap(ISODate.parse) else { return t("settings.vehicles.location.set") }
        let minutes = max(0, Int(now.timeIntervalSince(updated) / 60))
        let time: String
        if minutes < 1 { time = t("settings.vehicles.time.justNow") }
        else if minutes < 60 { time = t("settings.vehicles.time.minutesAgo", ["count": minutes]) }
        else if minutes < 1440 { time = t("settings.vehicles.time.hoursAgo", ["count": minutes / 60]) }
        else { time = t("settings.vehicles.time.daysAgo", ["count": minutes / 1440]) }
        return t("settings.vehicles.location.updated", ["time": time])
    }
}
