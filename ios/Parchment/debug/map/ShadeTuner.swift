#if DEBUG
import Foundation
import Observation
import ParchmentKit

/// `useBuildingShadeTuner`: the building lighting levers the Developer page moves, read by the map on every change.
/// Values are the session's only and start from the current flavor's tuning.
@MainActor
@Observable
final class ShadeTuner {
    static let shared = ShadeTuner()

    struct Lever: Identifiable {
        let key: String
        let label: String
        let range: ClosedRange<Double>
        let step: Double
        var format: (Double) -> String = { String(Int($0.rounded())) }
        var id: String { key }
    }

    struct Group: Identifiable {
        let title: String
        var toggle: (key: String, label: String)?
        let levers: [Lever]
        var id: String { title }
    }

    nonisolated static let intensity = "intensity"
    nonisolated static let sunAzimuth = "sunAzimuth"
    nonisolated static let sunAltitude = "sunAltitude"

    static let groups: [Group] = {
        let percent: (Double) -> String = { "\(Int(($0 * 100).rounded()))%" }
        let points: (Double) -> String = { String(format: "%.2f pt", $0) }
        let number: (Double) -> String = { String(format: "%.2f", $0) }
        let degrees: (Double) -> String = { "\(Int($0.rounded()))°" }
        return [
            Group(title: "Sun", toggle: ("followSun", "Follow the real sun"), levers: [
                Lever(key: intensity, label: "Sun hardness", range: 0...0.9, step: 0.01, format: percent),
                Lever(key: sunAzimuth, label: "Bearing", range: 0...359, step: 1, format: degrees),
                Lever(key: sunAltitude, label: "Height", range: -5...90, step: 1, format: degrees),
            ]),
            Group(title: "Walls", levers: [
                Lever(key: "strength", label: "Contact strength", range: 0...1, step: 0.01, format: percent),
                Lever(key: "band", label: "Contact height", range: 0.05...1, step: 0.01, format: percent),
                Lever(key: "edge", label: "Roofline edge", range: 0...1, step: 0.01, format: percent),
                Lever(key: "edgeWidth", label: "Edge width", range: 0...8, step: 0.05, format: points),
            ]),
            Group(title: "Cast shadow", toggle: ("groundFx", "Ground effects"), levers: [
                Lever(key: "shadowAlpha", label: "Darkness at noon", range: 0...1, step: 0.01, format: percent),
                Lever(key: "fadeZoom", label: "Fade-in zooms", range: 0.1...4, step: 0.1, format: number),
                Lever(key: "topDownOpacity", label: "Top-down opacity", range: 0...1, step: 0.01, format: percent),
            ]),
            Group(title: "Ground occlusion", levers: [
                Lever(key: "aoIntensity", label: "Intensity", range: 0...2, step: 0.01, format: number),
                Lever(key: "aoRadiusMin", label: "Radius min", range: 0...200, step: 1),
                Lever(key: "aoRadiusMax", label: "Radius max", range: 0...400, step: 1),
            ]),
        ]
    }()

    var toggles: [String: Bool] = [:]
    private(set) var values: [String: Double] = [:]
    /// The map's own values, for levers not moved yet.
    @ObservationIgnored private(set) var base: [String: Double] = [:]

    func isOn(_ key: String) -> Bool { toggles[key] ?? true }

    func value(_ key: String) -> Double { values[key] ?? base[key] ?? 0 }

    func set(_ key: String, _ value: Double) { values[key] = value }

    func reset() {
        toggles = [:]
        values = [:]
    }

    /// The map reports what it would draw without the tuner, so sliders start there.
    func record(tuning: [String: JSONValue], intensity: Double, sun: (azimuth: Double, altitude: Double)) {
        var base = tuning.compactMapValues(\.numberValue)
        base[Self.intensity] = intensity
        base[Self.sunAzimuth] = (sun.azimuth * 180 / .pi + 360).truncatingRemainder(dividingBy: 360)
        base[Self.sunAltitude] = sun.altitude * 180 / .pi
        self.base = base
    }

    /// What the map applies: the engine options the levers and toggles set, the light's intensity, and the held sun.
    var overrides: [String: JSONValue] {
        var options = values.filter { ![Self.intensity, Self.sunAzimuth, Self.sunAltitude].contains($0.key) }.mapValues(JSONValue.number)
        if !isOn("enabled") { options["enabled"] = .bool(false) }
        if !isOn("groundFx") {
            options["sunShadows"] = .bool(false)
            options["groundOcclusion"] = .bool(false)
        }
        return options
    }

    var intensityOverride: Double? { values[Self.intensity] }

    /// Radians, while the sun is held by hand.
    var heldSun: (azimuth: Double, altitude: Double)? {
        guard !isOn("followSun") else { return nil }
        return (value(Self.sunAzimuth) * .pi / 180, value(Self.sunAltitude) * .pi / 180)
    }
}
#endif
