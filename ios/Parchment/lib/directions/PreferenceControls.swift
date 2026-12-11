import Foundation

// What `useRoutingPreferenceControls`, `PreferenceRow.vue` and `RoutingModeFields.vue` decide: which control each
// routing preference gets from the engine, the hint at a slider's position, and the unit conversions.

nonisolated enum PreferenceSupport: Equatable, Sendable {
    /// A 0–1 weight.
    case range
    /// An on/off flag.
    case boolean
    case unsupported
}

/// A weight that becomes a directional switch where the engine only takes a flag.
nonisolated struct WeightPreference: Equatable, Sendable {
    var key: String
    var label: String
    /// Without one the weight has no switch form.
    var toggleLabel: String?
    var on: Double = 1
    var off: Double = 0
    /// Avoid-style switches read as on below the midpoint.
    var onBelow = false
    var fallback = 0.5
    var endLabels: (String, String)?

    static func == (a: WeightPreference, b: WeightPreference) -> Bool {
        a.key == b.key && a.toggleLabel == b.toggleLabel && a.on == b.on && a.off == b.off && a.onBelow == b.onBelow && a.fallback == b.fallback
    }

    /// Off-midpoint reads as on in the switch's direction.
    func isChecked(_ value: Double?) -> Bool {
        let weight = value ?? fallback
        return onBelow ? weight < 0.5 : weight > 0.5
    }

    func flag(_ checked: Bool) -> Double { checked ? on : off }
}

nonisolated enum PreferenceControls {
    private static let hintStops = 5

    /// The engine the rider picked, else the first.
    static func selectedEngine(_ engines: [RoutingEngine], stored: String?) -> RoutingEngine? {
        engines.first { $0.integrationId == stored } ?? engines.first
    }

    /// No engine metadata means every preference is a weight.
    static func support(_ key: String, engine: RoutingEngine?) -> PreferenceSupport {
        guard let supported = engine?.supportedPreferences else { return .range }
        switch supported[key] {
        case .string("range"): return .range
        case .string("boolean"): return .boolean
        default: return .unsupported
        }
    }

    /// The control a weight gets: a slider, its switch, or nothing.
    static func weightControl(_ preference: WeightPreference, engine: RoutingEngine?) -> PreferenceSupport {
        switch support(preference.key, engine: engine) {
        case .range: .range
        case .boolean: preference.toggleLabel == nil ? .unsupported : .boolean
        case .unsupported: .unsupported
        }
    }

    /// `directions.preferences.hints.<key>.<0–4>` for a weight.
    static func hintKey(_ key: String, value: Double) -> String {
        "directions.preferences.hints.\(key).\(min(Int((value * Double(hintStops - 1)).rounded()), hintStops - 1))"
    }

    private static let kphToMph = 0.621371
    private static let metersPerMile = 1609.344

    /// Walking speed as shown: km/h, or mph to one decimal.
    static func walkingSpeed(kph: Double, metric: Bool) -> Double {
        metric ? kph : (kph * kphToMph * 10).rounded() / 10
    }

    static func walkingSpeedKph(_ shown: Double, metric: Bool) -> Double {
        metric ? shown : (shown / kphToMph * 10).rounded() / 10
    }

    static func cyclingSpeed(kph: Double, metric: Bool) -> Double {
        metric ? kph : (kph * kphToMph).rounded()
    }

    static func cyclingSpeedKph(_ shown: Double, metric: Bool) -> Double {
        metric ? shown : (shown / kphToMph).rounded()
    }

    /// Max walking as shown: km or mi to one decimal.
    static func maxWalking(meters: Double, metric: Bool) -> Double {
        metric ? (meters / 100).rounded() / 10 : (meters / metersPerMile * 10).rounded() / 10
    }

    static func maxWalkingMeters(_ shown: Double, metric: Bool) -> Double {
        metric ? (shown * 1000).rounded() : (shown * metersPerMile).rounded()
    }

    static let bicycleTypes = ["Road", "City", "Mountain"]

    /// The weights by mode, with the switch each becomes (`RoutingModeFields.vue`).
    static let hills = WeightPreference(key: "hills", label: "hills", toggleLabel: "avoidHills", on: 0, off: 0.5, onBelow: true)
    static let litPaths = WeightPreference(key: "litPaths", label: "litPaths", toggleLabel: "preferLitPaths", on: 1, off: 0, fallback: 0)
    static let safetyVsSpeed = WeightPreference(key: "safetyVsSpeed", label: "safetyVsSpeed", endLabels: ("safest", "fastest"))
    static let surfaceQuality = WeightPreference(key: "surfaceQuality", label: "surfaceQuality", toggleLabel: "preferPaved",
                                                 on: 1, off: 0.25, fallback: 0.25)
    static let highways = WeightPreference(key: "highways", label: "highways", toggleLabel: "avoidHighways", on: 0, off: 0.5, onBelow: true)
    static let tolls = WeightPreference(key: "tolls", label: "tolls", toggleLabel: "avoidTolls", on: 0, off: 0.5, onBelow: true)
    static let ferries = WeightPreference(key: "ferries", label: "ferries")
}
