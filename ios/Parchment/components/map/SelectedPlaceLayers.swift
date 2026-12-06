@preconcurrency import MapLibre
import UIKit

/// The open place on the map, as `addMarker(SELECTED_POI)` and `place-polygon-layer.service.ts` draw it:
/// the area's fill in the `middle` slot, its stroke in the `top` slot, and the pin above everything.
@MainActor
final class SelectedPlaceLayers {
    static let pinImage = "selected-poi"
    private static let pinLayerId = "selected-poi"
    private static let pinSourceId = "selected-poi-source-internal"
    private static let sourceId = "place-polygon-source-internal"
    private static let fillId = "place-polygon-fill-internal"
    private static let strokeId = "place-polygon-stroke-internal"
    /// The marker's tip sits 34.8 points down its 41-point image.
    private static let pinTipOffset = CGVector(dx: 0, dy: 41 - 34.8)

    private weak var style: MLNStyle?
    private var anchors: [String: String] = [:]
    private var place: SelectedPlace?
    private var accent: UIColor = .systemBlue

    /// A new style has none of these layers; add them again over it.
    func attach(to style: MLNStyle, styleJSON: String?) {
        self.style = style
        anchors = Self.slotAnchors(styleJSON)
        draw()
    }

    func show(_ place: SelectedPlace?) {
        guard place != self.place else { return }
        self.place = place
        draw()
    }

    func setAccent(_ accent: UIColor) {
        guard !accent.isEqual(self.accent) else { return }
        self.accent = accent
        guard let style else { return }
        (style.layer(withIdentifier: Self.fillId) as? MLNFillStyleLayer)?.fillColor = NSExpression(forConstantValue: accent)
        (style.layer(withIdentifier: Self.strokeId) as? MLNLineStyleLayer)?.lineColor = NSExpression(forConstantValue: accent)
    }

    private func draw() {
        guard let style else { return }
        drawOutline(style)
        drawPin(style)
    }

    private func drawOutline(_ style: MLNStyle) {
        let outline = place?.outline
        let shape = outline.flatMap { try? MLNShape(data: $0.data, encoding: String.Encoding.utf8.rawValue) }
        if let source = style.source(withIdentifier: Self.sourceId) as? MLNShapeSource {
            source.shape = shape
        } else {
            style.addSource(MLNShapeSource(identifier: Self.sourceId, shape: shape))
        }
        guard let source = style.source(withIdentifier: Self.sourceId) else { return }

        if style.layer(withIdentifier: Self.fillId) == nil {
            let fill = MLNFillStyleLayer(identifier: Self.fillId, source: source)
            fill.predicate = NSPredicate(format: "$geometryType == 'Polygon'")
            fill.fillColor = NSExpression(forConstantValue: accent)
            fill.fillOpacity = NSExpression(forConstantValue: 0.08)
            insert(fill, slot: "middle", into: style)
        }
        if style.layer(withIdentifier: Self.strokeId) == nil {
            let stroke = MLNLineStyleLayer(identifier: Self.strokeId, source: source)
            stroke.lineColor = NSExpression(forConstantValue: accent)
            stroke.lineOpacity = NSExpression(forConstantValue: 0.75)
            stroke.lineJoin = NSExpression(forConstantValue: "round")
            stroke.lineCap = NSExpression(forConstantValue: "round")
            stroke.lineWidth = NSExpression(mglJSONObject: ["interpolate", ["linear"], ["zoom"], 10, 0.2, 18, 3, 21, 6])
            insert(stroke, slot: "top", into: style)
        }
    }

    private func drawPin(_ style: MLNStyle) {
        let shape = place.map { place -> MLNPointFeature in
            let point = MLNPointFeature()
            point.coordinate = CLLocationCoordinate2D(latitude: place.center.lat, longitude: place.center.lng)
            return point
        }
        if let source = style.source(withIdentifier: Self.pinSourceId) as? MLNShapeSource {
            source.shape = shape
        } else {
            style.addSource(MLNShapeSource(identifier: Self.pinSourceId, shape: shape))
        }
        // Above every other layer, including ones added after the style loaded.
        if let layer = style.layer(withIdentifier: Self.pinLayerId) {
            guard style.layers.last != layer else { return }
            style.removeLayer(layer)
        }
        guard let source = style.source(withIdentifier: Self.pinSourceId) else { return }
        let pin = MLNSymbolStyleLayer(identifier: Self.pinLayerId, source: source)
        pin.iconImageName = NSExpression(forConstantValue: Self.pinImage)
        pin.iconAnchor = NSExpression(forConstantValue: "bottom")
        pin.iconOffset = NSExpression(forConstantValue: NSValue(cgVector: Self.pinTipOffset))
        pin.iconAllowsOverlap = NSExpression(forConstantValue: true)
        pin.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        style.addLayer(pin)
    }

    /// Before the slot's anchor layer, or on top when the style names none.
    private func insert(_ layer: MLNStyleLayer, slot: String, into style: MLNStyle) {
        if let anchor = anchors[slot].flatMap(style.layer(withIdentifier:)) {
            style.insertLayer(layer, below: anchor)
        } else {
            style.addLayer(layer)
        }
    }

    private static func slotAnchors(_ styleJSON: String?) -> [String: String] {
        guard let data = styleJSON?.data(using: .utf8),
              let style = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let slots = (style["metadata"] as? [String: Any])?["parchment:slots"] as? [String: Any]
        else { return [:] }
        return slots.compactMapValues { $0 as? String }
    }
}
