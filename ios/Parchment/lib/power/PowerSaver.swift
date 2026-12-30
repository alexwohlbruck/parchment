import Foundation

/// The web's `lib/power/power-saver.ts`. Battery saver level: `normal` trims the map's extras, `extreme` keeps only
/// what's needed to get there.
nonisolated enum PowerSaver: String, CaseIterable, Comparable, Sendable {
    case off, normal, extreme

    static func < (a: PowerSaver, b: PowerSaver) -> Bool {
        allCases.firstIndex(of: a)! < allCases.firstIndex(of: b)!
    }

    /// The level the battery calls for; `nil` when the device won't say.
    static func fromBattery(_ auto: PowerSaverAuto, _ battery: BatteryState?) -> PowerSaver {
        guard auto.enabled, let battery, !battery.charging else { return .off }
        // Compare at UIDevice precision. Widening 20% to Double puts it just above 0.2.
        if battery.level <= Float(auto.extremeAt) { return .extreme }
        if battery.level <= Float(auto.normalAt) { return .normal }
        return .off
    }

    /// The system's Low Power Mode counts as `normal`, so the user's choice or the battery can only go further.
    static func effective(choice: PowerSaver, fromBattery: PowerSaver, systemSaving: Bool) -> PowerSaver {
        max(choice, fromBattery, systemSaving ? .normal : .off)
    }

    /// How often to refresh live data that would otherwise poll every `base` seconds.
    func pollInterval(_ base: Double) -> Double {
        switch self {
        case .off: base
        case .normal: base * 3
        case .extreme: base * 6
        }
    }
}

/// Switches battery saver on by itself once the battery runs down. Levels are 0–1.
nonisolated struct PowerSaverAuto: Codable, Equatable, Sendable {
    var enabled = false
    var normalAt = 0.2
    var extremeAt = 0.1
}

nonisolated struct BatteryState: Equatable, Sendable {
    var level: Float
    var charging: Bool
}
