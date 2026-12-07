import Foundation

// The routing defaults from the web's lib/preferences/navigation-preferences.ts. Keys left undefined there are left out here.

nonisolated struct RoutingPreferenceSlices: Equatable, Sendable {
    var general: [String: JSONValue]
    var mode: [String: [String: JSONValue]]

    static let routingModes = [SelectedMode.walking, SelectedMode.biking, SelectedMode.transit, SelectedMode.driving]

    /// Keys shared by every mode; everything else is stored per mode.
    private static let generalKeys: Set<String> = [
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
