import Foundation
import ParchmentKit

/// `RouteCard.vue`'s mode glyphs and colours, matching the travel-mode palette.
nonisolated enum RouteModes {
    static let walking = "walking", cycling = "cycling", driving = "driving"

    static func icon(_ mode: String) -> IconLook {
        switch mode {
        case cycling: IconLook(icon: "Bike", iconPack: .lucide, color: "forest")
        case driving: IconLook(icon: "CarFront", iconPack: .lucide, color: "violet")
        default: IconLook(icon: "Footprints", iconPack: .lucide, color: "cobalt")
        }
    }

    /// The mode word, translated (`directions.modes.*`); the web shows the raw English word.
    static func label(_ mode: String) -> String { t("directions.modes.\(mode)") }

    /// The directions mode a route plans in (`backendMode`).
    static func directionsMode(_ mode: String) -> String { mode == cycling ? "biking" : mode }
}
