import Foundation

/// The web's `UnitSystem`.
nonisolated enum UnitSystem: String, CaseIterable, Sendable {
    case metric, imperial

    /// The device's measurement system, for someone who hasn't chosen.
    static func device(_ locale: Locale = .current) -> UnitSystem {
        locale.measurementSystem == .metric ? .metric : .imperial
    }
}
