@preconcurrency import MapLibre
import UIKit

/// The route guidance draws, as `guidance-route-layer.ts`: one line with line metrics, a case and a main layer in the
/// `middle` slot, each segment in its mode's colour and the part already travelled in grey.
struct GuidanceRouteDrawing: Equatable {
    struct Span: Equatable {
        var start: Double
        var color: String
        var caseColor: String
    }

    var points: [Coordinates]
    /// Each segment's start as a fraction of the line.
    var spans: [Span]
    /// The part travelled, as a fraction of the line.
    var travelled: Double
    /// Another way being offered, drawn faded under the route.
    var alternative: [Coordinates] = []

    static let travelledColor = "#9ca3af"
    static let travelledCaseColor = "#6b7280"

    init(route: NavRoute, travelledMeters: Double, alternative: [Coordinates] = []) {
        self.alternative = alternative
        points = route.points
        let length = max(route.length, 1)
        spans = route.segments.map {
            Span(start: $0.startDistance / length, color: TravelModeColors.segmentColor(mode: $0.mode, lineColor: $0.lineColor),
                 caseColor: TravelModeColors.segmentCaseColor(mode: $0.mode, lineColor: $0.lineColor))
        }
        travelled = min(max(travelledMeters / length, 0), 1)
    }

    /// `step` stops along line-progress: grey up to the travelled point, then each segment's colour.
    func stops(useCase: Bool) -> (first: String, stops: [Double: String]) {
        let grey = useCase ? Self.travelledCaseColor : Self.travelledColor
        let colour = { (span: Span) in useCase ? span.caseColor : span.color }
        var stops: [Double: String] = [:]
        for span in spans where span.start > travelled { stops[span.start] = colour(span) }
        let current = spans.last { $0.start <= travelled } ?? spans.first
        if travelled > 0, let current { stops[travelled] = colour(current) }
        let first = travelled > 0 ? grey : current.map(colour) ?? grey
        // A step expression needs at least one stop.
        if stops.isEmpty { stops[1] = current.map(colour) ?? first }
        return (first, stops)
    }
}

@MainActor
final class GuidanceRouteLayers {
    private static let sourceId = "guidance-route"
    private static let caseId = "guidance-route-case"
    private static let lineId = "guidance-route"
    private static let alternativeId = "guidance-alternative"

    private weak var style: MLNStyle?
    private var anchor: String?
    private var drawing: GuidanceRouteDrawing?
    private var drawnPoints: [Coordinates] = []

    func attach(to style: MLNStyle, styleJSON: String?) {
        self.style = style
        anchor = SelectedPlaceLayers.slotAnchors(styleJSON)["middle"] ?? SelectedPlaceLayers.slotAnchors(styleJSON)["route"]
        drawnPoints = []
        draw()
    }

    func show(_ drawing: GuidanceRouteDrawing?) {
        guard drawing != self.drawing else { return }
        self.drawing = drawing
        draw()
    }

    private func draw() {
        guard let style else { return }
        guard let drawing, drawing.points.count > 1 else { return clear(style) }
        if drawing.points != drawnPoints {
            clear(style)
            var coordinates = drawing.points.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
            let source = MLNShapeSource(identifier: Self.sourceId,
                                        shape: MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count)),
                                        options: [.lineDistanceMetrics: true])
            style.addSource(source)
            insert(line(Self.caseId, source, widths: [12: 6, 18: 22]), in: style)
            insert(line(Self.lineId, source, widths: [12: 4, 18: 16]), in: style)
            drawnPoints = drawing.points
        }
        (style.layer(withIdentifier: Self.caseId) as? MLNLineStyleLayer)?.lineGradient = Self.gradient(drawing.stops(useCase: true))
        (style.layer(withIdentifier: Self.lineId) as? MLNLineStyleLayer)?.lineGradient = Self.gradient(drawing.stops(useCase: false))
        drawAlternative(drawing.alternative, in: style)
    }

    private func drawAlternative(_ points: [Coordinates], in style: MLNStyle) {
        var coordinates = points.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
        let shape = coordinates.count > 1 ? MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count)) : nil
        if let source = style.source(withIdentifier: Self.alternativeId) as? MLNShapeSource {
            source.shape = shape
            return
        }
        guard let shape, let routeCase = style.layer(withIdentifier: Self.caseId) else { return }
        let source = MLNShapeSource(identifier: Self.alternativeId, shape: shape)
        style.addSource(source)
        let layer = line(Self.alternativeId, source, widths: [12: 4, 18: 14])
        layer.lineColor = NSExpression(forConstantValue: UIColor(css: CSSColor("#6b7280")!))
        layer.lineOpacity = NSExpression(forConstantValue: 0.55)
        style.insertLayer(layer, below: routeCase)
    }

    private func line(_ id: String, _ source: MLNSource, widths: [Double: Double]) -> MLNLineStyleLayer {
        let layer = MLNLineStyleLayer(identifier: id, source: source)
        layer.lineWidth = NSExpression(forMLNInterpolating: .zoomLevelVariable, curveType: .exponential,
                                       parameters: NSExpression(forConstantValue: 1.5),
                                       stops: NSExpression(forConstantValue: widths.mapKeys(NSNumber.init(value:))))
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        return layer
    }

    private func insert(_ layer: MLNStyleLayer, in style: MLNStyle) {
        if let anchor = anchor.flatMap(style.layer(withIdentifier:)) {
            style.insertLayer(layer, below: anchor)
        } else {
            style.addLayer(layer)
        }
    }

    private func clear(_ style: MLNStyle) {
        for id in [Self.lineId, Self.caseId, Self.alternativeId] { if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) } }
        for id in [Self.sourceId, Self.alternativeId] { if let source = style.source(withIdentifier: id) { style.removeSource(source) } }
        drawnPoints = []
    }

    private static func gradient(_ stops: (first: String, stops: [Double: String])) -> NSExpression {
        let color = { (css: String) in UIColor(css: CSSColor(css) ?? CSSColor("#888888")!) }
        return NSExpression(forMLNStepping: .lineProgressVariable, from: NSExpression(forConstantValue: color(stops.first)),
                            stops: NSExpression(forConstantValue: Dictionary(uniqueKeysWithValues: stops.stops.map { (NSNumber(value: $0.key), color($0.value)) })))
    }
}

private extension Dictionary {
    func mapKeys<T: Hashable>(_ transform: (Key) -> T) -> [T: Value] {
        Dictionary<T, Value>(uniqueKeysWithValues: map { (transform($0.key), $0.value) })
    }
}
