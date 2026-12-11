import Foundation

/// When the map's compass shows, the web's `controlSettings.compass`.
nonisolated enum CompassVisibility: String, CaseIterable, Sendable {
    case always
    case whileRotating = "while-rotating"
    case never
}
