@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// A shaded area in the accent colour (`useAreaLayer`, `AREA_FILL_LAYER_SPEC`, `AREA_LINE_LAYER_SPEC`): a fill whose
/// opacity each feature carries, and a 1.5 pt outline at 0.65, under the search results and the pin.
@MainActor
final class AreaLayers {
    struct Area: Equatable {
        var id: String
        /// Outer rings, each closed or not, as `[lng, lat]` pairs read by `Coordinates`.
        var polygons: [[Coordinates]]
        var opacity: Double
    }

    let sourceId: String
    let fillId: String
    let lineId: String
    private weak var style: MLNStyle?
    private weak var mapView: MLNMapView?
    private var areas: [Area] = []
    private var accentHex: String?

    init(sourceId: String, fillId: String, lineId: String) {
        self.sourceId = sourceId
        self.fillId = fillId
        self.lineId = lineId
    }

    func attach(to style: MLNStyle, mapView: MLNMapView) {
        self.style = style
        self.mapView = mapView
        accentHex = nil
        draw()
    }

    func show(_ areas: [Area]) {
        guard areas != self.areas else { return paint() }
        self.areas = areas
        draw()
    }

    /// The area under a point, topmost first, in a box `hitSize` points wide.
    func area(at point: CGPoint, hitSize: CGFloat) -> String? {
        guard let mapView, style?.layer(withIdentifier: fillId)?.isVisible == true else { return nil }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        return mapView.visibleFeatures(in: box, styleLayerIdentifiers: [fillId]).first?.attribute(forKey: "id") as? String
    }

    private func draw() {
        guard let style else { return }
        let features = areas.map { area -> MLNShape & MLNFeature in
            let polygons = area.polygons.map { ring -> MLNPolygon in
                var points = ring.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
                return MLNPolygon(coordinates: &points, count: UInt(points.count))
            }
            let feature: MLNShape & MLNFeature = polygons.count == 1
                ? MLNPolygonFeature(coordinates: polygons[0].coordinates, count: polygons[0].pointCount)
                : MLNMultiPolygonFeature(polygons: polygons)
            feature.attributes = ["id": area.id, "opacity": area.opacity]
            return feature
        }
        let shape = MLNShapeCollectionFeature(shapes: features)
        if let source = style.source(withIdentifier: sourceId) as? MLNShapeSource {
            source.shape = shape
        } else {
            let source = MLNShapeSource(identifier: sourceId, shape: shape)
            style.addSource(source)
            let fill = MLNFillStyleLayer(identifier: fillId, source: source)
            fill.fillOpacity = NSExpression(forKeyPath: "opacity")
            let line = MLNLineStyleLayer(identifier: lineId, source: source)
            line.lineWidth = NSExpression(forConstantValue: 1.5)
            line.lineOpacity = NSExpression(forConstantValue: 0.65)
            line.lineJoin = NSExpression(forConstantValue: "round")
            line.lineCap = NSExpression(forConstantValue: "round")
            insert(fill, into: style)
            insert(line, into: style)
        }
        style.layer(withIdentifier: fillId)?.isVisible = !areas.isEmpty
        style.layer(withIdentifier: lineId)?.isVisible = !areas.isEmpty
        paint()
    }

    private func paint() {
        guard let style, let mapView else { return }
        let accent = Theme.primaryUIColor.resolvedColor(with: mapView.traitCollection)
        guard accent.hexString != accentHex else { return }
        accentHex = accent.hexString
        (style.layer(withIdentifier: fillId) as? MLNFillStyleLayer)?.fillColor = NSExpression(forConstantValue: accent)
        (style.layer(withIdentifier: lineId) as? MLNLineStyleLayer)?.lineColor = NSExpression(forConstantValue: accent)
    }

    private func insert(_ layer: MLNStyleLayer, into style: MLNStyle) {
        let above = [SavedPlacesLayers.circlesId, SearchResultsLayers.labelsId, SelectedPlaceLayers.pinLayerId]
        if let below = above.lazy.compactMap({ style.layer(withIdentifier: $0) }).first {
            style.insertLayer(layer, below: below)
        } else {
            style.addLayer(layer)
        }
    }
}
