@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The open map tool on the map (`tool-layers.ts`, `MeasureDot.vue`, `MapCrosshair.vue`): lines and fills as style
/// layers in the `route` slot, and the dots, the crosshair and its guide on a view over the map, so a drag or a camera
/// move never round-trips through the style.
@MainActor
final class MapToolLayers: NSObject {
    private enum Id {
        static let line = "measure-line", fill = "measure-fill", circle = "radius-circle", bands = "isochrone-bands"
        static let fillLayer = "measure-fill-layer", lineCase = "measure-line-case", lineLayer = "measure-line-layer"
        static let radiusFill = "radius-fill-layer", radiusLine = "radius-line-layer"
        static let bandsFill = "isochrone-fill-layer", bandsLine = "isochrone-line-layer"
    }

    private let store: MapToolsStore
    private weak var mapView: MLNMapView?
    private weak var style: MLNStyle?
    private var anchor: String?
    private let overlay = MapToolOverlay()
    private let pan = UIPanGestureRecognizer()
    private let inputs = InputKindRecognizer()
    private var pressStart: CGPoint?
    private var grabOffset: CGVector = .zero
    private var drawn: Drawn?
    private var accentHex: String?

    /// What the style layers show, so a redraw touches only what changed.
    private struct Drawn: Equatable {
        var line: [Coordinates] = []
        var closed = false
        var circle: [Coordinates] = []
        var bands: [IsochroneBand] = []
    }

    init(store: MapToolsStore = .shared) {
        self.store = store
        super.init()
    }

    func install(on mapView: MLNMapView) {
        self.mapView = mapView
        overlay.frame = mapView.bounds
        overlay.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        overlay.onLayout = { [weak self] in self?.cameraDidChange() }
        mapView.addSubview(overlay)

        pan.addTarget(self, action: #selector(dragged(_:)))
        pan.maximumNumberOfTouches = 1
        pan.delegate = self
        for case let other as UIPanGestureRecognizer in mapView.gestureRecognizers ?? [] { other.require(toFail: pan) }
        mapView.addGestureRecognizer(pan)

        inputs.onInput = { [weak self] input in
            guard let self, store.activeTool != .none else { return }
            let mode = PlacementMode.for(input, media: .init(anyFine: true, primaryCoarse: false))
            if store.placementMode != mode { store.placementMode = mode }
        }
        inputs.delegate = self
        mapView.addGestureRecognizer(inputs)
        mapView.addInteraction(UIPointerInteraction(delegate: self))
        store.project = project
        observe()
    }

    func attach(to style: MLNStyle, styleJSON: String?) {
        self.style = style
        anchor = SelectedPlaceLayers.slotAnchors(styleJSON)["route"]
        drawn = nil
        accentHex = nil
        sync()
    }

    // MARK: Taps

    /// Takes a single tap while a tool is shown: a dot's own action, else the tool's, so nothing under it opens.
    func tap(at point: CGPoint) -> Bool {
        guard store.isShown, let mapView else { return false }
        if let dot = dot(at: point) {
            store.tapDot(dot)
        } else {
            store.tap(Measure.Click(coordinate: coordinate(point, in: mapView), point: point), project: project)
        }
        return true
    }

    // MARK: Camera

    /// Moves the dots and the guide, and points the crosshair anew; nothing else runs per frame.
    func cameraDidChange() {
        guard let mapView, store.isShown else { return }
        let target = crosshairPoint(in: mapView)
        let crosshairOn = store.placementMode == .crosshair
        store.crosshairMoved(crosshairOn ? Measure.Click(coordinate: coordinate(target, in: mapView), point: target) : nil,
                             project: project)
        overlay.layout(dots: store.dots.map { ($0.dot, project($0.at)) }, held: store.drag?.dot,
                       crosshair: crosshairOn ? target : nil, guideFrom: guideStart, preview: previewRing)
    }

    /// The centre of the map left visible below the status bar and above the tool's sheet.
    private func crosshairPoint(in mapView: MLNMapView) -> CGPoint {
        let top = mapView.safeAreaInsets.top
        let bottom = min(store.sheetTop ?? mapView.bounds.height, mapView.bounds.height)
        return CGPoint(x: mapView.bounds.midX, y: (top + max(bottom, top)) / 2)
    }

    private var guideStart: CGPoint? {
        guard store.activeTool == .measure, store.placementMode == .crosshair, !store.isMeasureClosed, store.drag == nil,
              let last = store.measurePoints.last else { return nil }
        return project(last)
    }

    /// Circle's preview while the crosshair sets the radius, drawn here rather than in the style each frame.
    private var previewRing: [CGPoint]? {
        guard store.activeTool == .radius, !store.radiusConfirmed, let center = store.radiusCenter, store.radiusMeters > 0
        else { return nil }
        return Measure.circle(center, radius: store.radiusMeters).compactMap(project)
    }

    private var project: Measure.Project {
        { [weak mapView] c in
            guard let mapView else { return nil }
            let coordinate = CLLocationCoordinate2D(latitude: c.lat, longitude: c.lng)
            return mapView.isCoordinateOccluded(coordinate) ? nil : mapView.convert(coordinate, toPointTo: mapView)
        }
    }

    private func coordinate(_ point: CGPoint, in mapView: MLNMapView) -> Coordinates {
        let c = mapView.convert(point, toCoordinateFrom: mapView)
        return Coordinates(lat: c.latitude, lng: c.longitude)
    }

    /// The nearest dot within half the 44 pt hit area.
    private func dot(at point: CGPoint) -> MapToolsStore.Dot? {
        store.dots.compactMap { dot, at -> (MapToolsStore.Dot, CGFloat)? in
            project(at).map { (dot, Measure.distance($0, point)) }
        }
        .filter { $0.1 <= MapToolOverlay.hitSize / 2 }
        .min { $0.1 < $1.1 }?.0
    }

    // MARK: Drawing

    private func observe() {
        withObservationTracking { sync() } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        cameraDidChange()
    }

    private func sync() {
        let shown = store.isShown
        overlay.isHidden = !shown
        overlay.setAccent(ThemeStore.shared.accentColor, dark: mapView?.traitCollection.userInterfaceStyle == .dark)
        overlay.setDots(shown ? store.dots.map(\.dot) : [], labels: dotLabels, actions: dotActions)
        var next = Drawn()
        if shown {
            switch store.activeTool {
            case .measure:
                next.line = store.effectiveMeasurePoints
                next.closed = store.isMeasureClosed
            case .radius where store.radiusConfirmed:
                if let center = store.effectiveRadiusCenter, store.radiusMeters > 0 {
                    next.circle = Measure.circle(center, radius: store.radiusMeters)
                }
            case .isochrone:
                next.bands = store.isochrone.bands
            default:
                break
            }
        }
        draw(next)
    }

    private func draw(_ next: Drawn) {
        guard let style, let mapView else { return }
        let accent = Theme.primaryUIColor.resolvedColor(with: mapView.traitCollection).hexString
        if style.source(withIdentifier: Id.line) == nil { addLayers(to: style) }
        if accent != accentHex {
            accentHex = accent
            paint(style, accent: accent)
        }
        guard next != drawn else { return }
        let old = drawn
        drawn = next
        if next.line != old?.line || next.closed != old?.closed {
            var line = next.line.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
            let polyline = line.count >= 2 ? MLNPolylineFeature(coordinates: &line, count: UInt(line.count)) : nil
            polyline?.attributes = [Self.profileKey: GroundProfile.of([next.line.map { [$0.lng, $0.lat] }])]
            (style.source(withIdentifier: Id.line) as? MLNShapeSource)?.shape = polyline
            (style.source(withIdentifier: Id.fill) as? MLNShapeSource)?.shape =
                next.closed && line.count >= 4 ? MLNPolygonFeature(coordinates: &line, count: UInt(line.count)) : nil
        }
        if next.circle != old?.circle {
            var ring = next.circle.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
            let circle = ring.count >= 4 ? MLNPolygonFeature(coordinates: &ring, count: UInt(ring.count)) : nil
            circle?.attributes = [Self.profileKey: GroundProfile.of([next.circle.map { [$0.lng, $0.lat] }])]
            (style.source(withIdentifier: Id.circle) as? MLNShapeSource)?.shape = circle
        }
        if next.bands != old?.bands {
            let features = Isochrone.drawOrder(next.bands).map { band -> MLNShape & MLNFeature in
                let feature = Self.feature(band.geometry)
                feature.attributes = ["opacity": band.opacity, "bucket": band.bucket,
                                      Self.profileKey: GroundProfile.of(Array(band.geometry.polygons.joined()))]
                return feature
            }
            (style.source(withIdentifier: Id.bands) as? MLNShapeSource)?.shape = MLNShapeCollectionFeature(shapes: features)
        }
    }

    private static func polygon(_ rings: [[[Double]]]) -> MLNPolygonFeature {
        func coords(_ ring: [[Double]]) -> [CLLocationCoordinate2D] { ring.map { CLLocationCoordinate2D(latitude: $0[1], longitude: $0[0]) } }
        let holes = rings.dropFirst().map { ring -> MLNPolygon in
            var c = coords(ring)
            return MLNPolygon(coordinates: &c, count: UInt(c.count))
        }
        var outer = coords(rings.first ?? [])
        return MLNPolygonFeature(coordinates: &outer, count: UInt(outer.count), interiorPolygons: holes)
    }

    private static func feature(_ geometry: IsochroneGeometry) -> MLNShape & MLNFeature {
        let polygons = geometry.polygons
        if polygons.count == 1 { return polygon(polygons[0]) }
        return MLNMultiPolygonFeature(polygons: polygons.map(polygon))
    }

    private func addLayers(to style: MLNStyle) {
        let sources = [Id.line, Id.fill, Id.circle, Id.bands].map { MLNShapeSource(identifier: $0, shape: nil) }
        sources.forEach(style.addSource)
        let (line, fill, circle, bands) = (sources[0], sources[1], sources[2], sources[3])

        let bandsFill = MLNFillStyleLayer(identifier: Id.bandsFill, source: bands)
        bandsFill.fillOpacity = NSExpression(forKeyPath: "opacity")
        let bandsLine = Self.line(Id.bandsLine, bands, width: 1.5)
        bandsLine.lineOpacity = NSExpression(forConstantValue: 0.65)
        let radiusFill = MLNFillStyleLayer(identifier: Id.radiusFill, source: circle)
        radiusFill.fillOpacity = NSExpression(forConstantValue: 0.18)
        let measureFill = MLNFillStyleLayer(identifier: Id.fillLayer, source: fill)
        measureFill.fillOpacity = NSExpression(forConstantValue: 0.18)
        for layer in [bandsFill, bandsLine, radiusFill, Self.line(Id.radiusLine, circle, width: 3), measureFill,
                      Self.line(Id.lineCase, line, width: 6), Self.line(Id.lineLayer, line, width: 3)] as [MLNStyleLayer] {
            insert(layer, in: style)
        }
    }

    private static let profileKey = "groundProfile"

    /// Drawn above the 3D buildings, as the web's `drawnOverlayLayer`.
    private static func line(_ id: String, _ source: MLNSource, width: Double) -> MLNLineStyleLayer {
        let layer = MLNLineStyleLayer(identifier: id, source: source)
        layer.lineElevationProfile = NSExpression(mglJSONObject: ["coalesce", ["get", profileKey], ""])
        layer.lineDepthOcclusionFactor = NSExpression(forConstantValue: 0)
        layer.lineWidth = NSExpression(forConstantValue: width)
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        return layer
    }

    private func paint(_ style: MLNStyle, accent: String) {
        let color = UIColor(css: CSSColor(accent) ?? CSSColor("#888888")!)
        let casing = UIColor(css: CSSColor(TravelMode.adjustLightness(accent, -22)) ?? CSSColor("#555555")!)
        for id in [Id.bandsFill, Id.radiusFill, Id.fillLayer] {
            (style.layer(withIdentifier: id) as? MLNFillStyleLayer)?.fillColor = NSExpression(forConstantValue: color)
        }
        for id in [Id.bandsLine, Id.radiusLine, Id.lineLayer] {
            (style.layer(withIdentifier: id) as? MLNLineStyleLayer)?.lineColor = NSExpression(forConstantValue: color)
        }
        (style.layer(withIdentifier: Id.lineCase) as? MLNLineStyleLayer)?.lineColor = NSExpression(forConstantValue: casing)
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

    // MARK: Accessibility

    private var dotLabels: [String] {
        store.dots.enumerated().map { index, item in
            let value = String(format: "%.5f, %.5f", item.at.lat, item.at.lng)
            return "\(t("library.routeBuilder.point.numbered", ["n": index + 1])), \(value)"
        }
    }

    private var dotActions: [[UIAccessibilityCustomAction]] {
        let store = store
        return store.dots.map { item in
            var actions = [UIAccessibilityCustomAction(name: t("library.routeBuilder.point.remove")) { _ in
                if case .measure(let i) = item.dot { store.removePoint(i) } else { store.tapDot(item.dot) }
                return true
            }]
            if item.dot == .measure(0), store.isMeasureClosed || store.measurePoints.count >= 3 {
                let name = t(store.isMeasureClosed ? "measure.openLoop" : "library.routeBuilder.closeLoop")
                actions.append(UIAccessibilityCustomAction(name: name) { _ in store.tapDot(.measure(0)); return true })
            }
            if item.dot == .radiusEdge { actions.removeAll() }
            return actions
        }
    }

    // MARK: Dragging

    @objc private func dragged(_ recognizer: UIPanGestureRecognizer) {
        guard let mapView else { return }
        let point = recognizer.location(in: mapView)
        let at = coordinate(CGPoint(x: point.x + grabOffset.dx, y: point.y + grabOffset.dy), in: mapView)
        switch recognizer.state {
        case .began:
            guard let start = pressStart, let dot = dot(at: start), let center = store.dots.first(where: { $0.dot == dot }).flatMap({ project($0.at) })
            else { return }
            grabOffset = CGVector(dx: center.x - start.x, dy: center.y - start.y)
            store.beginDrag(dot, at: coordinate(center, in: mapView))
        case .changed:
            store.moveDrag(to: at)
        case .ended:
            store.moveDrag(to: at)
            store.endDrag(cancelled: false)
        default:
            store.endDrag(cancelled: true)
        }
    }
}

extension MapToolLayers: UIGestureRecognizerDelegate {
    func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        if recognizer === pan, let mapView { pressStart = touch.location(in: mapView) }
        return true
    }

    /// Only a touch that lands on a draggable dot takes the gesture before the map can pan.
    func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard recognizer === pan else { return true }
        guard store.isShown, let start = pressStart, let dot = dot(at: start) else { return false }
        return store.canDrag(dot)
    }

    func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
        recognizer === inputs
    }
}

extension MapToolLayers: UIPointerInteractionDelegate {
    func pointerInteraction(_ interaction: UIPointerInteraction, regionFor request: UIPointerRegionRequest,
                            defaultRegion: UIPointerRegion) -> UIPointerRegion? {
        store.isShown ? defaultRegion : nil
    }

    func pointerInteraction(_ interaction: UIPointerInteraction, styleFor region: UIPointerRegion) -> UIPointerStyle? {
        let path = UIBezierPath()
        for (from, to) in [(CGPoint(x: -9, y: 0), CGPoint(x: 9, y: 0)), (CGPoint(x: 0, y: -9), CGPoint(x: 0, y: 9))] {
            path.move(to: from)
            path.addLine(to: to)
        }
        return UIPointerStyle(shape: .path(path.cgPath.copy(strokingWithWidth: 2, lineCap: .round, lineJoin: .round, miterLimit: 1)
            .asBezierPath))
    }
}

private extension CGPath {
    var asBezierPath: UIBezierPath { UIBezierPath(cgPath: self) }
}

/// Reports what kind of input touched the map, and never recognizes.
private final class InputKindRecognizer: UIGestureRecognizer {
    var onInput: ((PlacementMode.Input) -> Void)?

    override init(target: Any?, action: Selector?) {
        super.init(target: target, action: action)
        cancelsTouchesInView = false
        delaysTouchesBegan = false
        delaysTouchesEnded = false
    }

    convenience init() { self.init(target: nil, action: nil) }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        if let touch = touches.first {
            switch touch.type {
            case .direct: onInput?(.touch)
            case .pencil: onInput?(.pencil)
            case .indirectPointer: onInput?(.pointer)
            default: break
            }
        }
        state = .failed
    }
}
