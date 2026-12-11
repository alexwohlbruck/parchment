import Foundation
import ParchmentKit

// The web's travel-mode.ts, travel-mode-colors.ts and segment-colors.ts.

nonisolated enum TravelMode {
    /// The planner says `biking`; everything client-side says `cycling`.
    static func canonical(_ mode: String) -> String {
        mode == "biking" ? "cycling" : mode
    }

    /// A GTFS colour as CSS hex, with the `#` added when it's missing.
    static func routeHex(_ color: String) -> String {
        color.hasPrefix("#") ? color : "#" + color
    }

    /// The colour `delta` points of HSL lightness lighter (or darker, when negative); unparseable colours pass through.
    static func adjustLightness(_ hex: String, _ delta: Double) -> String {
        guard let hsl = parseColorToHSL(hex) else { return hex }
        return hslToHex(hsl.h, hsl.s, min(100, max(0, hsl.l + delta)))
    }
}

/// Hex colours per mode, from the palette ramps. Main-actor because `PaletteHue` is.
enum TravelModeColors {
    private static func ramp(_ hue: PaletteHue) -> (main: String, casing: String) {
        (hex(hue.ramp[4]), hex(hue.ramp[6]))
    }

    private static func hex(_ argb: UInt32) -> String {
        String(format: "#%06x", argb & 0xFFFFFF)
    }

    /// Main (400) and case (600) colours per mode.
    private static let colors: [String: (main: String, casing: String)] = [
        "walking": ramp(.cobalt),
        "driving": ramp(.violet),
        "cycling": ramp(.forest),
        "biking": ramp(.forest),
        "transit": ramp(.parchment),
        "motorcycle": ramp(.coral),
        "truck": ramp(.compass),
    ]

    private static let defaultColors = ramp(.parchment)

    static func color(_ mode: String) -> String {
        (colors[mode] ?? defaultColors).main
    }

    static func caseColor(_ mode: String) -> String {
        (colors[mode] ?? defaultColors).casing
    }

    static func segmentColor(mode: String, lineColor: String?) -> String {
        lineColor?.nilIfEmpty.map(TravelMode.routeHex) ?? color(mode)
    }

    static func segmentCaseColor(mode: String, lineColor: String?) -> String {
        guard lineColor?.isEmpty == false else { return caseColor(mode) }
        return TravelMode.adjustLightness(segmentColor(mode: mode, lineColor: lineColor), -12)
    }
}
