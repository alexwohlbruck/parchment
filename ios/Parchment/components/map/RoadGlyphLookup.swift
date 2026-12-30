@preconcurrency import MapLibre
import ParchmentKit

extension MLNMapView {
    /// The painted road arrows drawn near `at`, for reading a turn's lanes off the map.
    func roadGlyphs(near at: Coordinates) -> [RoadGlyph] {
        guard let source = style?.source(withIdentifier: "detail") as? MLNVectorTileSource else { return [] }
        let s = 0.0015
        let area = MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: at.lat - s, longitude: at.lng - s * 1.5),
                                       ne: CLLocationCoordinate2D(latitude: at.lat + s, longitude: at.lng + s * 1.5))
        var seen = Set<String>()
        return source.features(sourceLayerIdentifiers: ["road_glyphs"], in: area, predicate: nil).compactMap { feature in
            guard let point = feature as? MLNPointFeature, let glyph = feature.attribute(forKey: "glyph") as? String,
                  glyph.hasPrefix("road-arrow"),
                  seen.insert(String(format: "%.6f,%.6f", point.coordinate.latitude, point.coordinate.longitude)).inserted
            else { return nil }
            let direction = (feature.attribute(forKey: "direction") as? NSNumber)?.doubleValue ?? 0
            return RoadGlyph(glyph: glyph, direction: direction,
                             position: Coordinates(lat: point.coordinate.latitude, lng: point.coordinate.longitude))
        }
    }
}
