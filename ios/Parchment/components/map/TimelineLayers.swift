@preconcurrency import MapLibre
import UIKit

/// `timeline-layer.service.ts`: every trip in its mode's case and main colours in the `middle` slot, and a plain pin
/// at every stop above them. Nothing is left behind when there's nothing to draw.
@MainActor
final class TimelineLayers {
    private static let pathsSourceId = "timeline-paths"
    private static let caseId = "timeline-paths-case"
    private static let lineId = "timeline-paths-line"
    private static let transitSourceId = "timeline-transit"
    private static let transitId = "timeline-transit"
    private static let stopsSourceId = "timeline-stops"
    private static let stopsId = "timeline-stops"

    private weak var style: MLNStyle?
    private var anchor: String?
    private var dark = false
    private var drawing: TimelineDrawing?

    func attach(to style: MLNStyle, styleJSON: String?, dark: Bool) {
        self.style = style
        self.dark = dark
        anchor = SelectedPlaceLayers.slotAnchors(styleJSON)["middle"]
        draw()
    }

    func show(_ drawing: TimelineDrawing?) {
        let drawing = drawing?.isEmpty == true ? nil : drawing
        guard drawing != self.drawing else { return }
        self.drawing = drawing
        draw()
    }

    private func draw() {
        guard let style else { return }
        clear(style)
        guard let drawing else { return }
        let lines = drawing.paths.map { path -> MLNPolylineFeature in
            var coordinates = path.points.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
            let feature = MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count))
            feature.attributes = ["mode": path.mode, "case": TravelModeColors.caseColor(path.mode), "main": TravelModeColors.color(path.mode)]
            return feature
        }
        let paths = MLNShapeSource(identifier: Self.pathsSourceId, shape: MLNShapeCollectionFeature(shapes: lines))
        style.addSource(paths)
        insertInSlot(line(Self.caseId, paths, colorKey: "case", width: 8), in: style)
        insertInSlot(line(Self.lineId, paths, colorKey: "main", width: 6), in: style)

        let legs = drawing.rides.map { ride -> MLNPolylineFeature in
            var coordinates = ride.points.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
            let feature = MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count))
            feature.attributes = ["color": TravelModeColors.segmentColor(mode: "transit", lineColor: ride.lineColor)]
            return feature
        }
        let transit = MLNShapeSource(identifier: Self.transitSourceId, shape: MLNShapeCollectionFeature(shapes: legs))
        style.addSource(transit)
        insertInSlot(line(Self.transitId, transit, colorKey: "color", width: 4), in: style)

        let pins = drawing.stops.map { stop -> MLNPointFeature in
            let feature = MLNPointFeature()
            feature.coordinate = CLLocationCoordinate2D(latitude: stop.lat, longitude: stop.lng)
            return feature
        }
        let stops = MLNShapeSource(identifier: Self.stopsSourceId, shape: MLNShapeCollectionFeature(shapes: pins))
        style.addSource(stops)
        let layer = MLNSymbolStyleLayer(identifier: Self.stopsId, source: stops)
        layer.iconImageName = NSExpression(forConstantValue: pinImage(in: style))
        layer.iconAllowsOverlap = NSExpression(forConstantValue: true)
        layer.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        if let pin = style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: pin)
        } else {
            style.addLayer(layer)
        }
    }

    private func clear(_ style: MLNStyle) {
        for id in [Self.stopsId, Self.transitId, Self.lineId, Self.caseId] {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        }
        for id in [Self.stopsSourceId, Self.transitSourceId, Self.pathsSourceId] {
            if let source = style.source(withIdentifier: id) { style.removeSource(source) }
        }
    }

    private func line(_ id: String, _ source: MLNSource, colorKey: String, width: Double) -> MLNLineStyleLayer {
        let layer = MLNLineStyleLayer(identifier: id, source: source)
        layer.lineColor = NSExpression(mglJSONObject: ["to-color", ["get", colorKey]])
        layer.lineWidth = NSExpression(forConstantValue: width)
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        layer.lineOcclusionOpacity = NSExpression(forConstantValue: 0.5)
        return layer
    }

    private func insertInSlot(_ layer: MLNStyleLayer, in style: MLNStyle) {
        if let anchor = anchor.flatMap(style.layer(withIdentifier:)) {
            style.insertLayer(layer, below: anchor)
        } else if let pin = style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: pin)
        } else {
            style.addLayer(layer)
        }
    }

    /// The default `MapPin` marker in the `default` category colour, as `TimelineStopMarker.vue` draws every stop.
    private func pinImage(in style: MLNStyle) -> String {
        let paint = SavedPlacesLayers.markerPaint(CategoryPaletteStore.shared.color("default", dark: dark), dark: dark)
        let name = "timeline-stop|\(paint.plate)|\(paint.ink)"
        if style.image(forName: name) == nil {
            style.setImage(PoiBadgeRenderer.draw(icon: "MapPin", pack: .lucide, parts: paint, metrics: BasemapStyleService.shared.poiBadgeMetrics()),
                           forName: name)
        }
        return name
    }
}
