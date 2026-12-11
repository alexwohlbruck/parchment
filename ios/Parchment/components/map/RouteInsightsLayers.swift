@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// `useRouteInsightsLayer`: the route's line coloured by the chart's profile, on its line but under its arrows, a picked
/// climb glowing under the line, and the chart's scrub point above it.
@MainActor
final class RouteInsightsLayers {
    private enum Id {
        static let profile = "route-insights-profile"
        static let hover = "route-insights-hover"
        static let highlight = "route-insights-highlight"
        /// The route lines' casings, which the highlight sits under.
        static let cases = ["route-builder-edit-line-case", "route-builder-line-case"]
        /// The route lines' arrows, which the profile sits under.
        static let arrows = ["route-builder-edit-line-oneway", "route-builder-line-oneway"]
    }

    private let store: RouteInsightsStore
    private weak var style: MLNStyle?
    private var drawnProfile: RouteInsightsStore.Profile??
    private var drawnHover: (point: [Double]?, color: String)?
    private var drawnHighlight: (line: [[Double]]?, color: String)?

    init(store: RouteInsightsStore = .shared) {
        self.store = store
        observe()
    }

    func attach(to style: MLNStyle) {
        self.style = style
        drawnProfile = nil
        drawnHover = nil
        drawnHighlight = nil
        sync()
    }

    /// The route lines redraw on their own, so the profile goes back under their arrows after they do.
    func restack() {
        drawnProfile = nil
        drawnHighlight = nil
        sync()
    }

    private func observe() {
        withObservationTracking { sync() } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
    }

    private func sync() {
        let profile = store.profile, hover = store.hover, highlight = store.highlight, color = store.color
        guard let style else { return }
        if drawnHighlight?.line != highlight || drawnHighlight?.color != color {
            drawnHighlight = (highlight, color)
            remove(Id.highlight, from: style)
            if let highlight, highlight.count > 1 { addHighlight(highlight, color: color, to: style) }
        }
        if drawnProfile == nil || drawnProfile! != profile {
            drawnProfile = .some(profile)
            remove(Id.profile, from: style)
            if let profile, profile.geometry.count > 1 { addProfile(profile, to: style) }
        }
        if drawnHover?.point != hover || drawnHover?.color != color {
            drawnHover = (hover, color)
            remove(Id.hover, from: style)
            if let hover, hover.count >= 2 { addHover(hover, color: color, to: style) }
        }
    }

    private func addProfile(_ profile: RouteInsightsStore.Profile, to style: MLNStyle) {
        var coordinates = profile.geometry.map { CLLocationCoordinate2D(latitude: $0[1], longitude: $0[0]) }
        let source = MLNShapeSource(identifier: Id.profile, shape: MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count)),
                                    options: [.lineDistanceMetrics: true])
        style.addSource(source)
        let layer = MLNLineStyleLayer(identifier: Id.profile, source: source)
        layer.lineWidth = NSExpression(forConstantValue: 5)
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        let colors = Dictionary(profile.stops.map { (NSNumber(value: $0.fraction), UIColor(css: CSSColor($0.color) ?? CSSColor("#888888")!)) }) { a, _ in a }
        layer.lineGradient = NSExpression(forMLNInterpolating: .lineProgressVariable, curveType: .linear, parameters: nil,
                                          stops: NSExpression(forConstantValue: colors))
        if let arrows = Id.arrows.lazy.compactMap(style.layer(withIdentifier:)).first {
            style.insertLayer(layer, below: arrows)
        } else if let line = ["route-builder-edit-line-main", "route-builder-line-main"].lazy.compactMap(style.layer(withIdentifier:)).first {
            style.insertLayer(layer, above: line)
        } else {
            style.addLayer(layer)
        }
    }

    private func addHighlight(_ line: [[Double]], color: String, to style: MLNStyle) {
        var coordinates = line.map { CLLocationCoordinate2D(latitude: $0[1], longitude: $0[0]) }
        let source = MLNShapeSource(identifier: Id.highlight, shape: MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count)))
        style.addSource(source)
        let layer = MLNLineStyleLayer(identifier: Id.highlight, source: source)
        layer.lineWidth = NSExpression(forConstantValue: 16)
        layer.lineOpacity = NSExpression(forConstantValue: 0.3)
        layer.lineBlur = NSExpression(forConstantValue: 1)
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        layer.lineColor = NSExpression(forConstantValue: UIColor(css: CSSColor(color) ?? CSSColor("#888888")!))
        if let casing = Id.cases.lazy.compactMap(style.layer(withIdentifier:)).first {
            style.insertLayer(layer, below: casing)
        } else {
            style.addLayer(layer)
        }
    }

    private func addHover(_ point: [Double], color: String, to style: MLNStyle) {
        let feature = MLNPointFeature()
        feature.coordinate = CLLocationCoordinate2D(latitude: point[1], longitude: point[0])
        let source = MLNShapeSource(identifier: Id.hover, shape: feature)
        style.addSource(source)
        let layer = MLNCircleStyleLayer(identifier: Id.hover, source: source)
        layer.circleRadius = NSExpression(forConstantValue: 6)
        layer.circleColor = NSExpression(forConstantValue: UIColor.white)
        layer.circleStrokeColor = NSExpression(forConstantValue: UIColor(css: CSSColor(color) ?? CSSColor("#888888")!))
        layer.circleStrokeWidth = NSExpression(forConstantValue: 3)
        layer.circlePitchAlignment = NSExpression(forConstantValue: "map")
        if let pin = style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: pin)
        } else {
            style.addLayer(layer)
        }
    }

    private func remove(_ id: String, from style: MLNStyle) {
        if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        if let source = style.source(withIdentifier: id) { style.removeSource(source) }
    }
}
