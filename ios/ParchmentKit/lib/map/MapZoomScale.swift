import Foundation

/// The zoom as VoiceOver says it: street, neighbourhood, city or region.
public nonisolated enum MapZoomScale: String, Sendable {
    case street, neighbourhood, city, region

    public init(zoom: Double) {
        self = switch zoom {
        case 15...: .street
        case 12..<15: .neighbourhood
        case 9..<12: .city
        default: .region
        }
    }

    public var label: String { t("watch.map.a11y.zoom.\(rawValue)") }
}
