@preconcurrency import MapLibre
import UIKit

/// A stop as the map draws it.
struct TripStopMarker: Equatable {
    var index: Int
    var point: Coordinates
    var name: String?
    /// The place's icon; nil draws the plain ring of Current location or an unnamed point.
    var icon: (name: String, pack: IconPack)?
    var category: String

    static func == (a: TripStopMarker, b: TripStopMarker) -> Bool {
        a.index == b.index && a.point == b.point && a.name == b.name && a.icon?.name == b.icon?.name
            && a.icon?.pack == b.icon?.pack && a.category == b.category
    }
}

/// The drawn trip and its stops, as `trip-group.ts` and `waypoints-layer.ts` draw them: per segment a case line under
/// a main line in the mode's or line's colour, dashed connectors between segments, all in the `route` slot, and the
/// stops above with their names. A long press on a stop drags it.
@MainActor
final class TripLayers {
    static let stopsLayerId = "trip-stops-internal"
    private static let stopsSourceId = "trip-stops-source-internal"
    private static let ringImage = "trip-stop-ring"

    private weak var style: MLNStyle?
    private var styleJSON: String?
    private var dark = false
    private var anchor: String?
    private var trip: TripOption?
    private var stops: [TripStopMarker] = []
    private var drawnTripId: String?
    private var layerIds: [String] = []
    private var sourceIds: [String] = []
    private var badges: Set<String> = []

    func attach(to style: MLNStyle, styleJSON: String?, dark: Bool) {
        self.style = style
        self.styleJSON = styleJSON
        self.dark = dark
        anchor = SelectedPlaceLayers.slotAnchors(styleJSON)["route"]
        drawnTripId = nil
        layerIds = []
        sourceIds = []
        badges = []
        if let layer = style.layer(withIdentifier: Self.stopsLayerId) { style.removeLayer(layer) }
        drawTrip()
        drawStops()
    }

    func show(trip: TripOption?, stops: [TripStopMarker]) {
        if trip?.id != self.trip?.id || trip?.segments.count != self.trip?.segments.count {
            self.trip = trip
            drawTrip()
        }
        if stops != self.stops {
            self.stops = stops
            drawStops()
        }
    }

    /// The stop under `point`, for starting a drag.
    func stopIndex(at point: CGPoint, in mapView: MLNMapView) -> Int? {
        guard style?.layer(withIdentifier: Self.stopsLayerId) != nil else { return nil }
        let box = CGRect(x: point.x - 22, y: point.y - 22, width: 44, height: 44)
        let feature = mapView.visibleFeatures(in: box, styleLayerIdentifiers: [Self.stopsLayerId]).first
        return (feature?.attribute(forKey: "index") as? NSNumber)?.intValue
    }

    /// Follows the finger while a stop is dragged, before the drop commits it.
    func preview(stop index: Int, at point: Coordinates) {
        guard let i = stops.firstIndex(where: { $0.index == index }) else { return }
        stops[i].point = point
        drawStops()
    }

    // MARK: Trip

    private func drawTrip() {
        guard let style else { return }
        guard trip?.id != drawnTripId || trip == nil else { return }
        for id in layerIds { if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) } }
        for id in sourceIds { if let source = style.source(withIdentifier: id) { style.removeSource(source) } }
        layerIds = []
        sourceIds = []
        drawnTripId = trip?.id
        guard let trip else { return }
        let group = "trip-\(trip.id)"
        for (i, segment) in trip.segments.enumerated() where segment.geometry.count >= 2 {
            let source = addLine("\(group)-segment-\(i)", segment.geometry, in: style)
            line("\(group)-segment-case-layer-\(i)", source, color: TravelModeColors.segmentCaseColor(mode: segment.mode, lineColor: segment.lineColor),
                 width: 8, in: style)
            line("\(group)-segment-layer-\(i)", source, color: TravelModeColors.segmentColor(mode: segment.mode, lineColor: segment.lineColor),
                 width: 6, in: style)
        }
        for i in trip.segments.indices.dropLast() {
            guard let from = trip.segments[i].geometry.last, let to = trip.segments[i + 1].geometry.first, from != to else { continue }
            let source = addLine("\(group)-connector-\(i)", [from, to], in: style)
            line("\(group)-connector-case-layer-\(i)", source, color: "#654f2c", width: 6, dashed: true, in: style)
            line("\(group)-connector-layer-\(i)", source, color: "#a18559", width: 4, dashed: true, in: style)
        }
    }

    private func addLine(_ id: String, _ points: [Coordinates], in style: MLNStyle) -> MLNSource {
        var coordinates = points.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
        let source = MLNShapeSource(identifier: id, shape: MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count)))
        style.addSource(source)
        sourceIds.append(id)
        return source
    }

    private func line(_ id: String, _ source: MLNSource, color: String, width: Double, dashed: Bool = false, in style: MLNStyle) {
        let layer = MLNLineStyleLayer(identifier: id, source: source)
        layer.lineColor = NSExpression(forConstantValue: UIColor(css: CSSColor(color) ?? CSSColor("#888888")!))
        layer.lineWidth = NSExpression(forConstantValue: width)
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        if dashed { layer.lineDashPattern = NSExpression(forConstantValue: [1, 2]) }
        if let anchor = anchor.flatMap(style.layer(withIdentifier:)) {
            style.insertLayer(layer, below: anchor)
        } else if let first = style.layer(withIdentifier: SearchResultsLayers.labelsId) ?? style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: first)
        } else {
            style.addLayer(layer)
        }
        layerIds.append(id)
    }

    // MARK: Stops

    private func drawStops() {
        guard let style else { return }
        let features = stops.map { stop -> MLNPointFeature in
            let feature = MLNPointFeature()
            feature.coordinate = CLLocationCoordinate2D(latitude: stop.point.lat, longitude: stop.point.lng)
            var attributes: [String: Any] = ["index": stop.index, "badge": badge(stop, in: style), "ink": dark ? "#FFFFFF" : "#1A1A1A"]
            if let name = stop.name, !name.isEmpty { attributes["name"] = name }
            feature.attributes = attributes
            return feature
        }
        let shape = MLNShapeCollectionFeature(shapes: features)
        if let source = style.source(withIdentifier: Self.stopsSourceId) as? MLNShapeSource {
            source.shape = shape
        } else {
            style.addSource(MLNShapeSource(identifier: Self.stopsSourceId, shape: shape))
        }
        guard style.layer(withIdentifier: Self.stopsLayerId) == nil, let source = style.source(withIdentifier: Self.stopsSourceId) else { return }
        let layer = SearchResultsLayers.poiLabelLayer(identifier: Self.stopsLayerId, source: source,
                                                      look: BasemapPoiLook.resolve(styleJSON: styleJSON), dark: dark)
        layer.predicate = nil
        layer.iconImageName = NSExpression(forKeyPath: "badge")
        layer.iconAllowsOverlap = NSExpression(forConstantValue: true)
        layer.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        layer.textAllowsOverlap = NSExpression(forConstantValue: true)
        layer.textOptional = NSExpression(forConstantValue: true)
        layer.textAnchor = NSExpression(forConstantValue: "top")
        layer.textOffset = NSExpression(forConstantValue: NSValue(cgVector: CGVector(dx: 0, dy: 1.1)))
        layer.textFontSize = NSExpression(forConstantValue: 13)
        layer.maximumTextWidth = NSExpression(forConstantValue: 8)
        if let pin = style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: pin)
        } else {
            style.addLayer(layer)
        }
    }

    private func badge(_ stop: TripStopMarker, in style: MLNStyle) -> String {
        guard let icon = stop.icon else {
            if !badges.contains(Self.ringImage) {
                style.setImage(Self.ring(dark: dark), forName: Self.ringImage)
                badges.insert(Self.ringImage)
            }
            return Self.ringImage
        }
        let paint = SavedPlacesLayers.markerPaint(CategoryPaletteStore.shared.color(stop.category, dark: dark), dark: dark)
        let name = "trip-stop|\(icon.pack.rawValue)|\(icon.name)|\(paint.plate)|\(paint.ink)"
        if !badges.contains(name) {
            style.setImage(PoiBadgeRenderer.draw(icon: icon.name, pack: icon.pack, parts: paint, metrics: BasemapStyleService.shared.poiBadgeMetrics()),
                           forName: name)
            badges.insert(name)
        }
        return name
    }

    /// A 16-point circle in the background colour with a 1.5-point border at 60 % and a soft shadow.
    private static func ring(dark: Bool) -> UIImage {
        let size = CGSize(width: 22, height: 22)
        return UIGraphicsImageRenderer(size: size).image { context in
            let rect = CGRect(x: 3, y: 3, width: 16, height: 16)
            let cg = context.cgContext
            cg.setShadow(offset: CGSize(width: 0, height: 1), blur: 2, color: UIColor.black.withAlphaComponent(0.25).cgColor)
            cg.setFillColor((dark ? UIColor(hex: 0x0D0D0D) : .white).cgColor)
            cg.fillEllipse(in: rect)
            cg.setShadow(offset: .zero, blur: 0)
            cg.setStrokeColor((dark ? UIColor.white : UIColor.black).withAlphaComponent(0.6).cgColor)
            cg.setLineWidth(1.5)
            cg.strokeEllipse(in: rect.insetBy(dx: 0.75, dy: 0.75))
        }
    }
}
