@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// A saved route's line, `[lng, lat]` pairs, in its mode's colours.
struct RouteLineDrawing: Equatable {
    var geometry: [[Double]]
    var mode: String
    var arrows: [RouteArrows.Piece] = []
}

/// The read-only half of the web's `route-builder-layer.ts`, for a saved route's page: a case and a main line in the
/// mode's colours, in the `route` slot, with a start and an end handle above.
@MainActor
final class RouteLineLayers {
    private static let sourceId = "route-builder-line"
    private static let caseId = "route-builder-line-case"
    private static let lineId = "route-builder-line-main"
    private static let endsSourceId = "route-builder-wp-source"
    private static let endsId = "route-builder-wp"
    private static let startImage = "route-builder-wp-start"
    private static let endImage = "route-builder-wp-end"

    private weak var style: MLNStyle?
    private var anchor: String?
    private var drawing: RouteLineDrawing?
    /// After the line is drawn again, for layers that sit among its layers.
    var onDraw: (() -> Void)?

    func attach(to style: MLNStyle, styleJSON: String?) {
        self.style = style
        anchor = SelectedPlaceLayers.slotAnchors(styleJSON)["route"]
        draw()
    }

    func show(_ drawing: RouteLineDrawing?) {
        guard drawing != self.drawing else { return }
        self.drawing = drawing
        draw()
    }

    private func draw() {
        guard let style else { return }
        clear(style)
        guard let drawing, drawing.geometry.count > 1 else { return }
        var coordinates = drawing.geometry.map { CLLocationCoordinate2D(latitude: $0[1], longitude: $0[0]) }
        let source = MLNShapeSource(identifier: Self.sourceId, shape: MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count)))
        style.addSource(source)
        insert(line(Self.caseId, source, color: TravelModeColors.caseColor(drawing.mode), width: 8), in: style)
        insert(line(Self.lineId, source, color: TravelModeColors.color(drawing.mode), width: 5), in: style)
        RouteArrowLayers.add(drawing.arrows, prefix: "route-builder", to: style,
                             below: anchor.flatMap(style.layer(withIdentifier:)) ?? style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId))
        defer { onDraw?() }

        let handle = PaletteHue.cobalt.shade(500)
        style.setImage(Self.endpoint(end: false, color: handle), forName: Self.startImage)
        style.setImage(Self.endpoint(end: true, color: handle), forName: Self.endImage)
        let first = coordinates[0], last = coordinates[coordinates.count - 1]
        // A closed loop starts and ends at one point, which shows one handle.
        var ends = [(first, Self.startImage)]
        if first.latitude != last.latitude || first.longitude != last.longitude { ends.append((last, Self.endImage)) }
        let features = ends.map { coordinate, image -> MLNPointFeature in
            let feature = MLNPointFeature()
            feature.coordinate = coordinate
            feature.attributes = ["image": image]
            return feature
        }
        let endsSource = MLNShapeSource(identifier: Self.endsSourceId, shape: MLNShapeCollectionFeature(shapes: features))
        style.addSource(endsSource)
        let layer = MLNSymbolStyleLayer(identifier: Self.endsId, source: endsSource)
        layer.iconImageName = NSExpression(forKeyPath: "image")
        layer.iconAllowsOverlap = NSExpression(forConstantValue: true)
        layer.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        if let pin = style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: pin)
        } else {
            style.addLayer(layer)
        }
    }

    private func clear(_ style: MLNStyle) {
        RouteArrowLayers.remove(prefix: "route-builder", from: style)
        for id in [Self.endsId, Self.lineId, Self.caseId] {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        }
        for id in [Self.endsSourceId, Self.sourceId] {
            if let source = style.source(withIdentifier: id) { style.removeSource(source) }
        }
    }

    private func line(_ id: String, _ source: MLNSource, color: String, width: Double) -> MLNLineStyleLayer {
        let layer = MLNLineStyleLayer(identifier: id, source: source)
        layer.lineColor = NSExpression(forConstantValue: UIColor(css: CSSColor(color) ?? CSSColor("#888888")!))
        layer.lineWidth = NSExpression(forConstantValue: width)
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        return layer
    }

    private func insert(_ layer: MLNStyleLayer, in style: MLNStyle) {
        if let anchor = anchor.flatMap(style.layer(withIdentifier:)) {
            style.insertLayer(layer, below: anchor)
        } else if let pin = style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: pin)
        } else {
            style.addLayer(layer)
        }
    }

    /// The builder's waypoint handle: a white disc ringed in the handle colour for the start, the reverse for the end.
    private static func endpoint(end: Bool, color: UIColor) -> UIImage {
        let size = CGSize(width: 28, height: 28)
        return UIGraphicsImageRenderer(size: size).image { context in
            let cg = context.cgContext
            let outer = CGRect(x: 4, y: 4, width: 20, height: 20)
            cg.setShadow(offset: CGSize(width: 0, height: 1), blur: 2, color: UIColor.black.withAlphaComponent(0.3).cgColor)
            cg.setFillColor((end ? color : .white).cgColor)
            cg.fillEllipse(in: outer)
            cg.setShadow(offset: .zero, blur: 0)
            let ring: CGFloat = end ? 3 : 2
            cg.setFillColor((end ? UIColor.white : color).cgColor)
            cg.fillEllipse(in: outer.insetBy(dx: ring, dy: ring))
            cg.setFillColor((end ? color : .white).cgColor)
            cg.fillEllipse(in: CGRect(x: 11, y: 11, width: 6, height: 6))
        }
    }
}
