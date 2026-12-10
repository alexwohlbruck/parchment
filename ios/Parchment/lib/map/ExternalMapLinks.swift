import Foundation
import ParchmentKit

/// The web's `lib/map/interaction/external-map-links.ts`: the spot in someone else's map or in an OSM editor. Each
/// service disagrees about coordinate order, zoom encoding and separators.
nonisolated enum ExternalMapService: String, CaseIterable, Sendable {
    case osm, google, apple, yandex, twoGis = "2gis"

    var name: String {
        switch self {
        case .osm: "OpenStreetMap"
        case .google: "Google Maps"
        case .apple: "Apple Maps"
        case .yandex: "Yandex Maps"
        case .twoGis: "2GIS"
        }
    }
}

nonisolated enum MapEditor: String, CaseIterable, Sendable {
    case id, rapid

    var name: String {
        switch self {
        case .id: "OpenStreetMap iD"
        case .rapid: "Rapid"
        }
    }
}

nonisolated enum ExternalMapLinks {
    /// Close enough to see individual buildings.
    private static let editorZoom = 18

    static func url(_ service: ExternalMapService, at point: Coordinates, zoom: Double) -> URL? {
        let lat = number(point.lat), lng = number(point.lng), z = number(zoom), whole = Int(zoom.rounded(.up))
        let text = switch service {
        case .osm: "https://www.openstreetmap.org/#map=\(whole)/\(lat)/\(lng)"
        case .google: "https://www.google.com/maps/@\(lat),\(lng),\(z)z"
        case .apple: "https://maps.apple.com/?ll=\(lat),\(lng)&z=\(z)"
        case .yandex: "https://yandex.com/maps/?ll=\(lng)%2C\(lat)&z=\(whole)"
        case .twoGis: "https://2gis.ae/?m=\(lng)%2C\(lat)%2F\(z)&immersive=on"
        }
        return URL(string: text)
    }

    static func editorURL(_ editor: MapEditor, at point: Coordinates) -> URL? {
        let lat = number(point.lat), lng = number(point.lng)
        let text = switch editor {
        case .id: "https://www.openstreetmap.org/edit?editor=id#map=\(editorZoom)/\(lat)/\(lng)"
        case .rapid: "https://mapwith.ai/rapid?#map=\(editorZoom)/\(lat)/\(lng)&photo_overlay=mapillary&photo=mapillary/147417114029979"
        }
        return URL(string: text)
    }

    /// As JavaScript prints a number: `14` rather than `14.0`.
    static func number(_ value: Double) -> String {
        value == value.rounded() && abs(value) < 1e15 ? String(Int(value)) : String(value)
    }
}
