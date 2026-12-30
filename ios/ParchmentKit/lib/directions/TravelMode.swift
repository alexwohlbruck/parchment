import Foundation

// The web's travel-mode.ts, travel-mode-colors.ts and segment-colors.ts.

public nonisolated enum TravelMode {
    /// The planner says `biking`; everything client-side says `cycling`.
    public static func canonical(_ mode: String) -> String {
        mode == "biking" ? "cycling" : mode
    }

    /// A GTFS colour as CSS hex, with the `#` added when it's missing.
    public static func routeHex(_ color: String) -> String {
        color.hasPrefix("#") ? color : "#" + color
    }
}
