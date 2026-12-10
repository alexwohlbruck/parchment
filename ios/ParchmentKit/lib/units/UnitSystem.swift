import Foundation

/// The web's `UnitSystem`.
public nonisolated enum UnitSystem: String, CaseIterable, Codable, Sendable {
    case metric, imperial

    /// The device's measurement system, for someone who hasn't chosen.
    public static func device(_ locale: Locale = .current) -> UnitSystem {
        locale.measurementSystem == .metric ? .metric : .imperial
    }
}
