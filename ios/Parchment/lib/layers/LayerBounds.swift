import Foundation
import ParchmentKit

/// Where a layer's data is (`lib/layers/editor/bounds.ts`), so the editor can fly to it once.
nonisolated enum LayerBounds {
    /// Bounds spanning most of the planet say nothing and would pull the camera out to the globe.
    static let worldSpan = 340.0

    static func fromBbox(_ bbox: [Double]?) -> PlaceGeometry.Bounds? {
        guard let bbox, bbox.count >= 4 else { return nil }
        let (minLng, minLat, maxLng, maxLat) = (bbox[0], bbox[1], bbox[2], bbox[3])
        guard [minLng, minLat, maxLng, maxLat].allSatisfy(\.isFinite), maxLng - minLng < worldSpan else { return nil }
        return PlaceGeometry.Bounds(minLat: minLat, minLng: minLng, maxLat: maxLat, maxLng: maxLng)
    }

    /// `turf.bbox` over any GeoJSON object: every position in it.
    static func ofGeoJson(_ document: JSONValue) -> PlaceGeometry.Bounds? {
        var box: [Double] = [.infinity, .infinity, -.infinity, -.infinity]
        func visit(_ value: JSONValue) {
            if let pair = value.arrayValue, pair.count >= 2, let lng = pair[0].numberValue, let lat = pair[1].numberValue {
                box = [min(box[0], lng), min(box[1], lat), max(box[2], lng), max(box[3], lat)]
            } else if let items = value.arrayValue {
                items.forEach(visit)
            } else if let object = value.objectValue {
                for key in ["coordinates", "geometry", "geometries", "features"] { object[key].map(visit) }
            }
        }
        visit(document)
        return fromBbox(box)
    }

    /// What the bounds depend on: changing a colour shouldn't fly again; changing the URL should.
    static func sourceDataKey(_ source: LayerDraft.Source) -> String {
        JSONText.string(.array([
            .string(source.kind), .string(source.mode), .string(source.url.trimmingCharacters(in: .whitespaces)),
            .array(source.tiles.map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.map(JSONValue.string)),
            .string(source.data.trimmingCharacters(in: .whitespacesAndNewlines)), source.coordinates ?? .null,
        ]))
    }

    /// The URL to fetch for bounds, when the spec doesn't answer by itself.
    enum Resolution: Equatable {
        case known(PlaceGeometry.Bounds?)
        case geoJson(URL)
        case tileJson(URL)
    }

    /// `resolveSpecBounds` up to its fetch: declared bounds win, then inline GeoJSON or image corners, then a URL.
    static func resolve(_ spec: [String: JSONValue]) -> Resolution {
        if let declared = fromBbox(spec["bounds"]?.arrayValue?.compactMap(\.numberValue)) { return .known(declared) }
        switch spec["type"]?.stringValue {
        case "geojson":
            if let text = spec["data"]?.stringValue {
                return URL(string: text.trimmingCharacters(in: .whitespaces)).flatMap { $0.scheme == nil ? nil : .geoJson($0) } ?? .known(nil)
            }
            return .known(spec["data"].flatMap(ofGeoJson))
        case "image":
            let corners = spec["coordinates"]?.arrayValue ?? []
            return .known(corners.isEmpty ? nil : ofGeoJson(.array(corners)))
        default:
            guard let text = spec["url"]?.stringValue?.trimmingCharacters(in: .whitespaces), !text.isEmpty, let url = URL(string: text) else {
                return .known(nil)
            }
            return .tileJson(url)
        }
    }
}
