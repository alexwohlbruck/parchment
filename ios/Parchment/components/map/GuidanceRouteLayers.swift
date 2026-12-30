@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The route guidance draws, as `guidance-route-layer.ts`: one line with line metrics, a case and a main layer in the
/// `middle` slot, each segment in its mode's colour and the part already travelled in grey.
struct GuidanceRouteDrawing: Equatable {
    struct Span: Equatable {
        /// Metres along the route.
        var start: Double
        var color: String
        var caseColor: String
    }

    var points: [Coordinates]
    var measures: [Double]
    var length: Double
    var spans: [Span]
    var structures: [JSONValue]
    var levels: [JSONValue]
    /// Metres travelled.
    var travelled: Double
    /// Another way being offered, drawn faded under the route.
    var alternative: [Coordinates] = []

    static let travelledColor = "#9ca3af"
    static let travelledCaseColor = "#6b7280"
    static let hiddenColor = "rgba(0, 0, 0, 0)"

    init(route: NavRoute, travelledMeters: Double, alternative: [Coordinates] = []) {
        self.alternative = alternative
        let line = RouteLine.drawnLine(route)
        points = line.points
        measures = line.cumulative
        length = route.length
        structures = route.segments.flatMap { leg in
            leg.structures.compactMap { StreetGraph.traversed($0, from: 0, until: leg.endDistance - leg.startDistance, offset: leg.startDistance) }
        }
        levels = route.edges.compactMap { edge in
            guard edge.endDistance > edge.startDistance, edge.roadEnvironment == "bridge" || edge.roadEnvironment == "tunnel" else { return nil }
            return .object(["from": .number(edge.startDistance), "until": .number(edge.endDistance),
                            "on": .string(edge.roadEnvironment == "bridge" ? "bridge" : "ground")])
        }
        spans = route.segments.map {
            Span(start: $0.startDistance, color: TravelModeColors.segmentColor(mode: $0.mode, lineColor: $0.lineColor),
                 caseColor: TravelModeColors.segmentCaseColor(mode: $0.mode, lineColor: $0.lineColor))
        }
        travelled = min(max(travelledMeters, 0), route.length)
    }

    /// The segment colour at `s`, as the deck overlay lays it.
    func colors(at s: Double) -> (color: String, caseColor: String)? {
        (spans.last { $0.start <= s } ?? spans.first).map { ($0.color, $0.caseColor) }
    }

    /// `step` stops along line-progress, as the web's `routeGradient`: grey up to the travelled point, then each
    /// segment's colour, and transparent where the route is laid over a deck instead.
    func stops(useCase: Bool, hidden: [DeckLift.Span] = []) -> (first: String, stops: [Double: String]) {
        let total = max(length, 1)
        let grey = useCase ? Self.travelledCaseColor : Self.travelledColor
        func colorAt(_ d: Double) -> String {
            if hidden.contains(where: { d >= $0.start && d < $0.end }) { return Self.hiddenColor }
            if d < travelled { return grey }
            guard let span = spans.last(where: { $0.start <= d }) ?? spans.first else { return grey }
            return useCase ? span.caseColor : span.color
        }
        let breaks = ([travelled] + spans.map(\.start) + hidden.flatMap { [$0.start, $0.end] })
            .filter { $0 > 0 && $0 < length }
            .sorted()
        let first = colorAt(0)
        var ordered: [(at: Double, color: String)] = []
        for d in breaks {
            let at = min(max(d / total, 0), 1)
            let color = colorAt(d)
            if color == (ordered.last?.color ?? first) { continue }
            // A step needs strictly ascending stops: one landing on its predecessor replaces it.
            if let last = ordered.last, at <= last.at { ordered[ordered.count - 1].color = color } else { ordered.append((at, color)) }
        }
        // A step expression needs at least one stop.
        if ordered.isEmpty { ordered = [(1, first)] }
        return (first, Dictionary(ordered.map { ($0.at, $0.color) }, uniquingKeysWith: { $1 }))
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
    private var hidden: [DeckLift.Span] = []

    func attach(to style: MLNStyle, styleFacts: BasemapStyleFacts) {
        self.style = style
        anchor = styleFacts.slots["middle"] ?? styleFacts.slots["route"]
        drawnPoints = []
        draw()
    }

    func show(_ drawing: GuidanceRouteDrawing?) {
        guard drawing != self.drawing else { return }
        self.drawing = drawing
        draw()
    }

    /// Leaves the stretches laid over bridge decks to them, as the web's `setHidden`.
    func setHidden(_ spans: [DeckLift.Span]) {
        let key = { (list: [DeckLift.Span]) in list.map { [$0.start.rounded(), $0.end.rounded()] } }
        guard key(spans) != key(hidden) else { return }
        hidden = spans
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
            insert(shownThrough(line(Self.caseId, source, widths: [12: 6, 18: 22])), in: style)
            insert(shownThrough(line(Self.lineId, source, widths: [12: 4, 18: 16])), in: style)
            drawnPoints = drawing.points
        }
        (style.layer(withIdentifier: Self.caseId) as? MLNLineStyleLayer)?.lineGradient = Self.gradient(drawing.stops(useCase: true, hidden: hidden))
        (style.layer(withIdentifier: Self.lineId) as? MLNLineStyleLayer)?.lineGradient = Self.gradient(drawing.stops(useCase: false, hidden: hidden))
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

    /// Half strength through the buildings and terrain in front of it, as Maps draws the route; set before the layer is
    /// added, since changing it later lays the tiles out again.
    private func shownThrough(_ layer: MLNLineStyleLayer) -> MLNLineStyleLayer {
        layer.lineOcclusionOpacity = NSExpression(forConstantValue: 0.5)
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
