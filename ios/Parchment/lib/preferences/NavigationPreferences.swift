import Foundation
import ParchmentKit

// The web's lib/preferences/navigation-preferences.ts. Routing keys left undefined there are left out here.

nonisolated struct RoutingPreferenceSlices: Equatable, Sendable {
    var general: [String: JSONValue]
    var mode: [String: [String: JSONValue]]

    static let routingModes = [SelectedMode.walking, SelectedMode.biking, SelectedMode.transit, SelectedMode.driving]

    /// Keys shared by every mode; everything else is stored per mode.
    static let generalKeys: Set<String> = [
        "ferries", "routingEngine", "useKnownVehicleLocations", "useKnownParkingLocations", "customModelOverride",
    ]

    static let defaults = RoutingPreferenceSlices(
        general: ["ferries": .number(0.5), "useKnownVehicleLocations": .bool(true), "useKnownParkingLocations": .bool(true)],
        mode: [
            SelectedMode.walking: ["hills": .number(0.5), "litPaths": .number(0)],
            SelectedMode.biking: ["hills": .number(0.5), "surfaceQuality": .number(0.25), "safetyVsSpeed": .number(0.5)],
            SelectedMode.driving: ["highways": .number(0.5), "tolls": .number(0.5), "preferHOV": .bool(false), "shortest": .bool(false)],
            SelectedMode.transit: [
                "maxWalkingDistance": .number(1000), "maxTransfers": .number(3),
                "transitBufferMinutes": .number(2), "wheelchairAccessible": .bool(false),
            ],
        ]
    )

    /// Stored preferences over the defaults; a legacy flat blob applies its per-mode keys to every mode.
    static func parse(_ stored: JSONValue?) -> RoutingPreferenceSlices {
        guard let root = stored?.objectValue else { return defaults }
        let overlay = { (base: [String: JSONValue], top: [String: JSONValue]) in base.merging(top) { _, new in new } }
        if let general = root["general"]?.objectValue, let modes = root["mode"]?.objectValue {
            return RoutingPreferenceSlices(
                general: overlay(defaults.general, general),
                mode: defaults.mode.reduce(into: [:]) { $0[$1.key] = overlay($1.value, modes[$1.key]?.objectValue ?? [:]) }
            )
        }
        let shared = root.filter { generalKeys.contains($0.key) }
        let perMode = root.filter { !generalKeys.contains($0.key) }
        return RoutingPreferenceSlices(
            general: overlay(defaults.general, shared),
            mode: defaults.mode.mapValues { overlay($0, perMode) }
        )
    }

    /// The request's preferences: general under the selected mode's slice. All modes send cycling's (a server limitation).
    func forMode(_ selectedMode: String) -> JSONValue {
        let key = selectedMode == SelectedMode.multi ? SelectedMode.biking : selectedMode
        return .object(general.merging(mode[key] ?? [:]) { _, new in new })
    }

    /// Each estimable mode's preferences, merged over the general ones (`useEstimatePreferences`).
    func forEstimates(_ modes: [String]) -> JSONValue {
        .object(modes.reduce(into: [:]) { $0[$1] = forMode($1) })
    }
}

extension RoutingPreferenceSlices {
    /// The JSON the store keeps and 11b syncs: `{ general, mode: { walking, biking, driving, transit } }`.
    var json: JSONValue {
        .object(["general": .object(general), "mode": .object(mode.mapValues { .object($0) })])
    }

    /// The general preferences under one mode's slice, as the controls read them.
    func merged(_ mode: String) -> [String: JSONValue] {
        general.merging(self.mode[mode] ?? [:]) { _, new in new }
    }

    /// Writes a key to the general slice or the mode's, wherever it belongs; nil removes it.
    func setting(_ key: String, _ value: JSONValue?, mode: String) -> RoutingPreferenceSlices {
        var next = self
        if Self.generalKeys.contains(key) { next.general[key] = value } else { next.mode[mode, default: [:]][key] = value }
        return next
    }
}

nonisolated enum NavigationPreferences {
    /// Trip mode tokens the rider can turn off (`TRIP_MODE_TOKENS`).
    static let tripModeTokens = ["transit", "biking", "bikeshare", "rideshare", "driving"]
    /// The ones Settings lists; rideshare is hidden.
    static let listedModeTokens = tripModeTokens.filter { $0 != "rideshare" }

    static let defaultWalkingSpeedKph = 5.1

    /// The excluded list with one token turned on or off, in token order.
    static func withModeEnabled(_ excluded: [String], token: String, enabled: Bool) -> [String] {
        tripModeTokens.filter { $0 == token ? !enabled : excluded.contains($0) }
    }

    /// How much faster than walking the rider can run, or nil when they shouldn't be asked to.
    static func runPace(_ routing: RoutingPreferenceSlices) -> Double? {
        let walking = routing.mode[SelectedMode.walking] ?? [:], transit = routing.mode[SelectedMode.transit] ?? [:]
        if walking["wheelchairAccessible"]?.boolValue == true || transit["wheelchairAccessible"]?.boolValue == true { return nil }
        if (walking["walkingSpeed"]?.numberValue ?? defaultWalkingSpeedKph) < defaultWalkingSpeedKph { return nil }
        return TripAdvice.runPaceFactor
    }
}
