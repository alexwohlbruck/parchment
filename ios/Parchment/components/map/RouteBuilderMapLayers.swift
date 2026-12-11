@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The route builder on the map (`route-builder-layer.ts`, `route-builder-line-editor.ts`): the line as style layers in
/// the `route` slot, straight legs dashed; the handles on a view over the map, as `MapToolLayers` does, so a drag never
/// round-trips through the style. Taps add points, a handle's tap opens its menu, a handle's drag moves it, and a drag
/// that starts on the line pulls out a via-point.
@MainActor
final class RouteBuilderMapLayers: NSObject {
    private enum Id {
        static let prefix = "route-builder-edit"
        static let source = "route-builder-edit-line"
        static let caseLayer = "route-builder-edit-line-case", line = "route-builder-edit-line-main"
        static let straight = "route-builder-edit-line-straight"
    }

    /// Near a handle the handle wins; the line takes drags within this of its centre.
    static let handleHit: CGFloat = 44
    static let lineHit: CGFloat = 32
    private static let handleClearance: CGFloat = 16

    private enum Drag {
        case point(Int)
        case line(leg: Int)
    }

    private let store: RouteBuilderStore
    private weak var mapView: MLNMapView?
    private weak var style: MLNStyle?
    private var anchor: String?
    private let overlay = RouteBuilderOverlay()
    private let crosshair = PlacementCrosshairView()
    private let inputs = PlacementInputRecognizer()
    private let pan = UIPanGestureRecognizer()
    private lazy var menu = UIEditMenuInteraction(delegate: self)
    private var menuIndex: Int?
    private var drag: Drag?
    private var dragAt: [Double]?
    private var drawn: Drawn?
    /// After the line is drawn again, for layers that sit among its layers.
    var onDraw: (() -> Void)?

    private struct Drawn: Equatable {
        var legs: [[[Double]]]
        var straight: [Bool]
        var mode: String
        var arrows: [RouteArrows.Piece]
    }

    init(store: RouteBuilderStore = .shared) {
        self.store = store
        super.init()
    }

    func install(on mapView: MLNMapView) {
        self.mapView = mapView
        overlay.frame = mapView.bounds
        overlay.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        mapView.addSubview(overlay)
        crosshair.frame = mapView.bounds
        crosshair.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        mapView.addSubview(crosshair)
        inputs.onInput = { [weak self] input in
            guard let self, store.isActive else { return }
            let mode = PlacementMode.for(input, media: .init(anyFine: true, primaryCoarse: false))
            if store.placementMode != mode { store.placementMode = mode }
        }
        mapView.addGestureRecognizer(inputs)
        pan.addTarget(self, action: #selector(dragged(_:)))
        pan.maximumNumberOfTouches = 1
        pan.delegate = self
        for case let other as UIPanGestureRecognizer in mapView.gestureRecognizers ?? [] { other.require(toFail: pan) }
        mapView.addGestureRecognizer(pan)
        mapView.addInteraction(menu)
        observe()
    }

    func attach(to style: MLNStyle, styleJSON: String?) {
        self.style = style
        anchor = SelectedPlaceLayers.slotAnchors(styleJSON)["route"]
        drawn = nil
        sync()
    }

    // MARK: State

    private func observe() {
        withObservationTracking { sync() } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
    }

    private func sync() {
        let active = store.isActive
        _ = store.waypoints
        _ = store.path
        _ = store.mode
        _ = store.placementMode
        _ = MapStore.shared.visibleArea
        overlay.isHidden = !active
        pan.isEnabled = active
        drawLine(active ? lineDrawing : nil)
        cameraDidChange()
    }

    /// One piece per leg when the path's legs match the points, so straight legs can be drawn apart.
    private var lineDrawing: Drawn? {
        let waypoints = store.waypoints
        guard waypoints.count >= 2 else { return nil }
        let legs = RouteArrows.legs(store.path?.segments ?? [])
        let arrows = RouteArrows.pieces(legs: legs, waypoints: waypoints, geometry: store.geometry)
        let straight = waypoints.dropFirst().map { $0.pathMode == RouteWaypoints.straight }
        if legs.count == waypoints.count - 1 {
            return Drawn(legs: legs, straight: straight, mode: store.mode, arrows: arrows)
        }
        if store.path == nil {
            return Drawn(legs: zip(waypoints, waypoints.dropFirst()).map { [[$0.lng, $0.lat], [$1.lng, $1.lat]] },
                         straight: straight, mode: store.mode, arrows: arrows)
        }
        return Drawn(legs: [store.geometry], straight: [false], mode: store.mode, arrows: arrows)
    }

    private func drawLine(_ next: Drawn?) {
        guard let style, next != drawn else { return }
        drawn = next
        for id in [Id.straight, Id.line, Id.caseLayer] {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        }
        if let source = style.source(withIdentifier: Id.source) { style.removeSource(source) }
        RouteArrowLayers.remove(prefix: Id.prefix, from: style)
        guard let next else { return }
        let features = zip(next.legs, next.straight).compactMap { leg, straight -> MLNPolylineFeature? in
            var coordinates = leg.filter { $0.count >= 2 }.map { CLLocationCoordinate2D(latitude: $0[1], longitude: $0[0]) }
            guard coordinates.count >= 2 else { return nil }
            let feature = MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count))
            feature.attributes = ["straight": straight]
            return feature
        }
        let source = MLNShapeSource(identifier: Id.source, shape: MLNShapeCollectionFeature(shapes: features))
        style.addSource(source)
        let color = UIColor(css: CSSColor(TravelModeColors.color(next.mode)) ?? CSSColor("#2563eb")!)
        let caseColor = UIColor(css: CSSColor(TravelModeColors.caseColor(next.mode)) ?? CSSColor("#1e3a8a")!)
        insert(line(Id.caseLayer, source, color: caseColor, width: 8, filter: nil), in: style)
        insert(line(Id.line, source, color: color, width: 5, filter: NSPredicate(format: "straight != YES")), in: style)
        let straight = line(Id.straight, source, color: color, width: 5, filter: NSPredicate(format: "straight == YES"))
        straight.lineDashPattern = NSExpression(forConstantValue: [1.2, 0.8])
        straight.lineCap = NSExpression(forConstantValue: "butt")
        insert(straight, in: style)
        RouteArrowLayers.add(next.arrows, prefix: Id.prefix, to: style, below: anchor.flatMap(style.layer(withIdentifier:)))
        onDraw?()
    }

    private func line(_ id: String, _ source: MLNSource, color: UIColor, width: Double, filter: NSPredicate?) -> MLNLineStyleLayer {
        let layer = MLNLineStyleLayer(identifier: id, source: source)
        layer.lineColor = NSExpression(forConstantValue: color)
        layer.lineWidth = NSExpression(forConstantValue: width)
        layer.lineJoin = NSExpression(forConstantValue: "round")
        layer.lineCap = NSExpression(forConstantValue: "round")
        layer.predicate = filter
        return layer
    }

    private func insert(_ layer: MLNStyleLayer, in style: MLNStyle) {
        if let anchor = anchor.flatMap(style.layer(withIdentifier:)) {
            style.insertLayer(layer, below: anchor)
        } else {
            style.addLayer(layer)
        }
    }

    // MARK: Overlay

    func cameraDidChange() {
        aim()
        guard store.isActive else { return }
        var handles = handlePoints()
        if case .point(let index)? = drag, let at = dragAt, let projected = project(at) {
            handles = handles.map { $0.index == index ? RouteBuilderOverlay.Handle(index: index, point: projected, kind: $0.kind) : $0 }
        }
        let ghost: CGPoint? = if case .line? = drag, let at = dragAt { project(at) } else { nil }
        overlay.render(handles, ghost: ghost)
    }

    /// Points the crosshair at the middle of the map the sheet leaves, while touch is placing and enough map shows to aim at.
    private func aim() {
        guard mapView != nil, store.isActive, store.placementMode == .crosshair, !MapStore.shared.isMapMostlyHidden else {
            store.crosshair = nil
            return crosshair.show(at: nil)
        }
        let target = PlacementMode.crosshairPoint(in: MapStore.shared.visibleArea)
        store.crosshair = position(target)
        crosshair.show(at: target)
    }

    /// The handles to draw: a closed loop shows only its start; turnarounds show a U-turn.
    private func handlePoints() -> [RouteBuilderOverlay.Handle] {
        let waypoints = store.waypoints
        let loop = store.isClosedLoop
        let turns = Set(store.turnarounds)
        return waypoints.enumerated().compactMap { index, waypoint in
            if loop, index == waypoints.count - 1 { return nil }
            guard let point = project([waypoint.lng, waypoint.lat]) else { return nil }
            let kind: RouteBuilderOverlay.Handle.Kind =
                index == 0 ? .start : index == waypoints.count - 1 ? .finish : turns.contains(index) ? .turnaround : .numbered(index + 1)
            return .init(index: index, point: point, kind: kind)
        }
    }

    private func project(_ p: [Double]) -> CGPoint? {
        guard let mapView else { return nil }
        let coordinate = CLLocationCoordinate2D(latitude: p[1], longitude: p[0])
        return mapView.isCoordinateOccluded(coordinate) ? nil : mapView.convert(coordinate, toPointTo: mapView)
    }

    private func position(_ point: CGPoint) -> [Double] {
        guard let mapView else { return [0, 0] }
        let c = mapView.convert(point, toCoordinateFrom: mapView)
        return [c.longitude, c.latitude]
    }

    private func handle(at point: CGPoint) -> Int? {
        handlePoints().map { ($0.index, hypot($0.point.x - point.x, $0.point.y - point.y)) }
            .filter { $0.1 <= Self.handleHit / 2 }.min { $0.1 < $1.1 }?.0
    }

    /// The leg under a point on the line, away from every handle.
    private func leg(at point: CGPoint) -> Int? {
        guard store.canRoute, !handlePoints().contains(where: { hypot($0.point.x - point.x, $0.point.y - point.y) < Self.handleClearance }) else {
            return nil
        }
        let legs = RouteLegs.split(store.geometry, store.waypoints)
        guard let hit = RouteLegs.nearest(legs, position(point)), let on = project(hit.point),
              hypot(on.x - point.x, on.y - point.y) <= Self.lineHit / 2 else { return nil }
        return hit.leg
    }

    // MARK: Taps

    /// Takes every single tap while the builder is open: a handle opens its menu, anywhere else adds a point, as the map
    /// tools take a tap under touch too.
    func tap(at point: CGPoint) -> Bool {
        guard store.isActive else { return false }
        if let index = handle(at: point), let anchor = handlePoints().first(where: { $0.index == index })?.point {
            menuIndex = index
            menu.presentEditMenu(with: UIEditMenuConfiguration(identifier: nil, sourcePoint: anchor))
        } else {
            store.add(position(point))
        }
        return true
    }

    @objc private func dragged(_ recognizer: UIPanGestureRecognizer) {
        guard let mapView else { return }
        let point = recognizer.location(in: mapView)
        switch recognizer.state {
        case .began:
            if let index = handle(at: point) {
                drag = .point(index)
            } else if let leg = leg(at: point) {
                drag = .line(leg: leg)
            }
            dragAt = position(point)
            UISelectionFeedbackGenerator().selectionChanged()
        case .changed:
            dragAt = position(point)
            cameraDidChange()
        case .ended:
            let at = position(point)
            switch drag {
            case .point(let index)?: store.move(index, to: at)
            case .line(let leg)?: store.insert(at, at: leg + 1)
            case nil: break
            }
            drag = nil
            dragAt = nil
            cameraDidChange()
        default:
            drag = nil
            dragAt = nil
            cameraDidChange()
        }
    }
}

extension RouteBuilderMapLayers: UIGestureRecognizerDelegate {
    func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard recognizer === pan, store.isActive, let mapView else { return false }
        let point = recognizer.location(in: mapView)
        return handle(at: point) != nil || leg(at: point) != nil
    }
}

extension RouteBuilderMapLayers: UIEditMenuInteractionDelegate {
    func editMenuInteraction(_ interaction: UIEditMenuInteraction, menuFor configuration: UIEditMenuConfiguration,
                             suggestedActions: [UIMenuElement]) -> UIMenu? {
        guard let index = menuIndex, store.waypoints.indices.contains(index) else { return nil }
        let store = store
        var items: [UIMenuElement] = []
        if store.isClosedLoop, index > 0, index < store.waypoints.count - 1 {
            items.append(UIAction(title: String(localized: "library.routeBuilder.point.startHere"), image: UIImage(systemName: "flag")) { _ in
                store.startLoop(at: index)
            })
        }
        if index > 0 {
            let straight = store.waypoints[index].pathMode == RouteWaypoints.straight
            let title = String(localized: straight ? "library.routeBuilder.point.roadsToHere" : "library.routeBuilder.point.straightToHere")
            items.append(UIAction(title: title, image: UIImage(systemName: straight ? "point.topleft.down.to.point.bottomright.curvepath" : "arrow.up.right")) { _ in
                store.setLegStraight(index, !straight)
            })
        }
        items.append(UIAction(title: String(localized: "library.routeBuilder.point.remove"), image: UIImage(systemName: "trash"),
                              attributes: .destructive) { _ in store.remove(index) })
        return UIMenu(title: store.label(of: index), children: items)
    }
}

/// The builder's handles (`RouteBuilderWaypointMarker`, `RouteBuilderTurnaroundMarker`), painted per camera frame.
final class RouteBuilderOverlay: UIView {
    struct Handle: Equatable {
        enum Kind: Equatable {
            case start, finish, turnaround
            case numbered(Int)
        }

        var index: Int
        var point: CGPoint
        var kind: Kind
    }

    private var handles: [Handle] = []
    private var ghost: CGPoint?
    private let accent = PaletteHue.cobalt.shade(500)

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        isOpaque = false
        backgroundColor = .clear
        contentMode = .redraw
    }

    required init?(coder: NSCoder) { fatalError() }

    func render(_ handles: [Handle], ghost: CGPoint?) {
        guard handles != self.handles || ghost != self.ghost else { return }
        self.handles = handles
        self.ghost = ghost
        setNeedsDisplay()
    }

    override func draw(_ rect: CGRect) {
        guard let context = UIGraphicsGetCurrentContext() else { return }
        for handle in handles.reversed() { draw(handle, in: context) }
        if let ghost { disc(ghost, size: 14, fill: .white, ring: accent, ringWidth: 2.5, in: context) }
    }

    private func draw(_ handle: Handle, in context: CGContext) {
        switch handle.kind {
        case .start:
            disc(handle.point, size: 20, fill: accent, ring: .white, ringWidth: 2, in: context)
            disc(handle.point, size: 6, fill: .white, ring: nil, ringWidth: 0, in: context)
        case .finish:
            disc(handle.point, size: 20, fill: .white, ring: accent, ringWidth: 3, in: context)
            disc(handle.point, size: 6, fill: accent, ring: nil, ringWidth: 0, in: context)
        case .numbered(let n):
            disc(handle.point, size: 18, fill: accent, ring: .white, ringWidth: 2, in: context)
            let text = NSAttributedString(string: "\(n)", attributes: [
                .font: UIFont.systemFont(ofSize: 10, weight: .semibold), .foregroundColor: UIColor.white,
            ])
            let size = text.size()
            text.draw(at: CGPoint(x: handle.point.x - size.width / 2, y: handle.point.y - size.height / 2))
        case .turnaround:
            disc(handle.point, size: 24, fill: .white, ring: accent, ringWidth: 2, in: context)
            if let glyph = UIImage(systemName: "arrow.uturn.down", withConfiguration: UIImage.SymbolConfiguration(pointSize: 11, weight: .bold))?
                .withTintColor(accent, renderingMode: .alwaysOriginal) {
                glyph.draw(at: CGPoint(x: handle.point.x - glyph.size.width / 2, y: handle.point.y - glyph.size.height / 2))
            }
        }
    }

    private func disc(_ center: CGPoint, size: CGFloat, fill: UIColor, ring: UIColor?, ringWidth: CGFloat, in context: CGContext) {
        let outer = CGRect(x: center.x - size / 2, y: center.y - size / 2, width: size, height: size)
        context.saveGState()
        if ring != nil { context.setShadow(offset: CGSize(width: 0, height: 1), blur: 3, color: UIColor.black.withAlphaComponent(0.35).cgColor) }
        context.setFillColor((ring ?? fill).cgColor)
        context.fillEllipse(in: outer)
        context.restoreGState()
        if ring != nil {
            context.setFillColor(fill.cgColor)
            context.fillEllipse(in: outer.insetBy(dx: ringWidth, dy: ringWidth))
        }
    }
}
