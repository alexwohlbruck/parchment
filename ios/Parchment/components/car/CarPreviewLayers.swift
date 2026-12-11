@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The car preview's routes (14h-a): every route drawn, the selected one on top in the driving colour and the others
/// faded under it.
@MainActor
final class CarPreviewLayers {
    private static let sourceId = "car-preview"
    private static let otherId = "car-preview-other"
    private static let caseId = "car-preview-case"
    private static let lineId = "car-preview-line"

    private weak var style: MLNStyle?
    private var anchor: String?
    private var routes: [[Coordinates]] = []
    private var selected = 0

    func attach(to style: MLNStyle, styleJSON: String?) {
        self.style = style
        let slots = SelectedPlaceLayers.slotAnchors(styleJSON)
        anchor = slots["middle"] ?? slots["route"]
        draw()
    }

    func show(_ routes: [[Coordinates]], selected: Int) {
        guard routes != self.routes || selected != self.selected else { return }
        self.routes = routes
        self.selected = selected
        draw()
    }

    private func draw() {
        guard let style else { return }
        // The selected route last, so it draws over the others where they share a road.
        let order = routes.indices.filter { $0 != selected } + (routes.indices.contains(selected) ? [selected] : [])
        let features = order.compactMap { index -> MLNPolylineFeature? in
            let points = routes[index]
            guard points.count > 1 else { return nil }
            var coordinates = points.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
            let line = MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count))
            line.attributes = ["selected": index == selected]
            return line
        }
        let shape = MLNShapeCollectionFeature(shapes: features)
        if let source = style.source(withIdentifier: Self.sourceId) as? MLNShapeSource {
            source.shape = shape
            return
        }
        guard !features.isEmpty else { return }
        let source = MLNShapeSource(identifier: Self.sourceId, shape: shape)
        style.addSource(source)
        let color = { (css: String) in UIColor(css: CSSColor(css) ?? CSSColor("#888888")!) }
        let selectedOnly = NSPredicate(format: "selected == YES")
        let other = line(Self.otherId, source, widths: [12: 4, 18: 14])
        other.predicate = NSPredicate(format: "selected == NO")
        other.lineColor = NSExpression(forConstantValue: color("#6b7280"))
        other.lineOpacity = NSExpression(forConstantValue: 0.55)
        let routeCase = line(Self.caseId, source, widths: [12: 6, 18: 22])
        routeCase.predicate = selectedOnly
        routeCase.lineColor = NSExpression(forConstantValue: color(TravelModeColors.segmentCaseColor(mode: "driving", lineColor: nil)))
        let main = line(Self.lineId, source, widths: [12: 4, 18: 16])
        main.predicate = selectedOnly
        main.lineColor = NSExpression(forConstantValue: color(TravelModeColors.segmentColor(mode: "driving", lineColor: nil)))
        for layer in [other, routeCase, main] {
            if let below = anchor.flatMap(style.layer(withIdentifier:)) { style.insertLayer(layer, below: below) } else { style.addLayer(layer) }
        }
    }

    private func line(_ id: String, _ source: MLNSource, widths: [Double: Double]) -> MLNLineStyleLayer {
        let layer = MLNLineStyleLayer(identifier: id, source: source)
        layer.lineWidth = NSExpression(forMLNInterpolating: .zoomLevelVariable, curveType: .exponential,
                                       parameters: NSExpression(forConstantValue: 1.5),
                                       stops: NSExpression(forConstantValue: Dictionary(uniqueKeysWithValues: widths.map { (NSNumber(value: $0.key), $0.value) })))
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        return layer
    }
}
