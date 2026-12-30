import Foundation
import ParchmentKit

// The web's `lib/guidance/vehicle-indicator.ts`: which puck each travel mode draws during navigation, and how big.

nonisolated enum VehicleModel: String, Codable, Equatable, Sendable {
    case hatchback, suv, pickup, bike
}

nonisolated enum VehicleIndicator: String, Codable, Equatable, Sendable {
    case arrow, hatchback, suv, pickup, bike

    var model: VehicleModel? { VehicleModel(rawValue: rawValue) }
}

nonisolated enum PuckMode: String, CaseIterable, Codable, Equatable, Sendable {
    case walking, cycling, driving
}

nonisolated struct VehiclePose: Equatable, Sendable {
    var model: VehicleModel
    var color: String
    var position: Coordinates
    var bearing: Double
    /// Metres above the ground, on a bridge deck.
    var lift: Double
    var routeMeasure: Double?
}

nonisolated struct VehicleChoice: Codable, Equatable, Sendable {
    var indicator: VehicleIndicator
    var color: String
}

/// Stored choices per puck mode; modes never set are absent.
typealias VehiclePreferences = [PuckMode: VehicleChoice]

nonisolated enum VehicleIndicators {
    static let puckModes: [PuckMode] = [.driving, .cycling, .walking]

    static let indicators: [PuckMode: [VehicleIndicator]] = [
        .driving: [.arrow, .hatchback, .suv, .pickup],
        .cycling: [.arrow, .bike],
        .walking: [.arrow],
    ]

    static let colors = ["#007aff", "#e5383b", "#f28c28", "#f2c230", "#2fa84f", "#7b5cd6", "#f2f2f2", "#3a3d42"]

    static let defaultColor = colors[0]

    static let defaultPreferences: VehiclePreferences = [
        .driving: VehicleChoice(indicator: .arrow, color: defaultColor),
        .cycling: VehicleChoice(indicator: .arrow, color: defaultColor),
        .walking: VehicleChoice(indicator: .arrow, color: defaultColor),
    ]

    /// Below this speed an unsnapped puck's heading is a guess, so the arrow gives way to a dot.
    private static let headingMinSpeed = 1.0
    /// On-screen length a model aims for, in points.
    private static let targetPixels: [VehicleModel: Double] = [.hatchback: 64, .suv: 68, .pickup: 72, .bike: 56]
    /// The most a model is enlarged past life size, so zoomed-out views do not draw a city block of car.
    private static let maxExaggeration = 10.0

    static func puckMode(_ travelMode: String) -> PuckMode {
        switch travelMode {
        case "driving", "motorcycle", "truck": .driving
        case "cycling", "biking": .cycling
        default: .walking
        }
    }

    /// The stored choice for a mode, falling back to the arrow for anything that mode does not offer.
    static func choice(_ preferences: VehiclePreferences?, travelMode: String) -> VehicleChoice {
        let mode = puckMode(travelMode)
        let stored = preferences?[mode]
        let indicator = stored.flatMap { indicators[mode]?.contains($0.indicator) == true ? $0.indicator : nil } ?? .arrow
        let color = stored.flatMap { isHexColor($0.color) ? $0.color : nil } ?? defaultColor
        return VehicleChoice(indicator: indicator, color: color)
    }

    /// `preferences` with `mode`'s vehicle changed, filling in defaults for modes never set.
    static func withVehicle(_ preferences: VehiclePreferences?, mode: PuckMode, indicator: VehicleIndicator? = nil, color: String? = nil) -> VehiclePreferences {
        var current = choice(preferences, travelMode: mode.rawValue)
        if let indicator { current.indicator = indicator }
        if let color { current.color = color }
        var next = defaultPreferences.merging(preferences ?? [:]) { _, stored in stored }
        next[mode] = current
        return next
    }

    /// The vehicle to draw: a flat arrow when 3D models aren't allowed.
    static func drawnVehicle(_ choice: VehicleChoice, allow3d: Bool) -> VehicleChoice {
        allow3d ? choice : VehicleChoice(indicator: .arrow, color: choice.color)
    }

    static func headingKnown(snapped: Bool, speed: Double) -> Bool {
        snapped || speed >= headingMinSpeed
    }

    /// Glyph colour that stays legible on a disc of `hex`.
    static func inkOn(_ hex: String) -> String {
        let (r, g, b) = hexToLinear(hex)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.45 ? "#1c1c1e" : "#ffffff"
    }

    /// sRGB hex to linear RGB, 0–1.
    static func hexToLinear(_ hex: String) -> (Double, Double, Double) {
        let n = Int(hex.dropFirst(), radix: 16) ?? 0
        func channel(_ v: Int) -> Double {
            let c = Double(v) / 255
            return c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        return (channel((n >> 16) & 255), channel((n >> 8) & 255), channel(n & 255))
    }

    /// How many times life size to draw a model of `length` metres: a steady size on screen, never smaller than life
    /// and never past the cap.
    static func vehicleScale(_ model: VehicleModel, length: Double, zoom: Double, lat: Double) -> Double {
        let wanted = (targetPixels[model] ?? 64) * CameraFraming.metersPerPixel(zoom: zoom, lat: lat) / length
        return min(maxExaggeration, max(1, wanted))
    }

    private static func isHexColor(_ value: String) -> Bool {
        value.count == 7 && value.hasPrefix("#") && value.dropFirst().allSatisfy(\.isHexDigit)
    }
}
