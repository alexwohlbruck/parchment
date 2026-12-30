@preconcurrency import MapLibre
import ParchmentKit

extension MLNMapView {
    /// The drivable streets near `at` from the basemap tiles already loaded; none before they're in.
    func roads(near at: Coordinates) -> [Road] {
        guard let source = style?.source(withIdentifier: "openmaptiles") as? MLNVectorTileSource else { return [] }
        let lat = 0.0025, lng = 0.0035
        let area = MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: at.lat - lat, longitude: at.lng - lng),
                                       ne: CLLocationCoordinate2D(latitude: at.lat + lat, longitude: at.lng + lng))
        return source.features(sourceLayerIdentifiers: ["transportation"], in: area, predicate: nil).flatMap { feature -> [Road] in
            guard Road.isDrivable(roadClass: feature.attribute(forKey: "class") as? String,
                                  service: feature.attribute(forKey: "service") as? String) else { return [] }
            let oneway = (feature.attribute(forKey: "oneway") as? NSNumber)?.intValue ?? 0
            let lines: [MLNPolyline]
            switch feature {
            case let multi as MLNMultiPolylineFeature: lines = multi.polylines
            case let line as MLNPolylineFeature: lines = [line]
            default: lines = []
            }
            return lines.compactMap { line in
                guard line.pointCount >= 2 else { return nil }
                var coordinates = [CLLocationCoordinate2D](repeating: .init(), count: Int(line.pointCount))
                line.getCoordinates(&coordinates, range: NSRange(location: 0, length: Int(line.pointCount)))
                return Road(points: coordinates.map { Coordinates(lat: $0.latitude, lng: $0.longitude) }, oneway: oneway)
            }
        }
    }
}
