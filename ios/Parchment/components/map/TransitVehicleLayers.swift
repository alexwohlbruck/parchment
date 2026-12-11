@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// What the map draws of live vehicles (`transit-vehicles-layer.ts`): their positions as polled, colours filled in,
/// and the shape each line's vehicles snap to.
nonisolated struct TransitVehicleDrawing: Equatable, Sendable {
    var vehicles: [TransitVehiclePosition]
    var selected: String?
    /// `[lng, lat]` pairs by `feedId:routeId`.
    var shapes: [String: [[Double]]] = [:]
    var stops: [VehicleTracks.ShapeStop] = []
}

/// The vehicles as a GeoJSON source under two symbol layers, the heading wedge and the badge, laid over everything.
/// Each vehicle keeps a track across polls and glides along it, redrawn at most 30 times a second while one moves, 15
/// while guiding, so the source isn't reset every other frame of the guidance camera.
@MainActor
final class TransitVehicleLayers {
    static let sourceId = "transit-vehicles"
    static let badgeId = "transit-vehicles"
    static let arrowId = "transit-vehicles-arrow"
    private static let staleMs = 120_000.0
    private static let badgeSize: CGFloat = 24

    private weak var style: MLNStyle?
    private var drawing: TransitVehicleDrawing?
    private let tracks = VehicleTrackSet()
    private var link: CADisplayLink?
    private var images = Set<String>()
    /// Routes whose shape was asked for once, found or not.
    private var shapeRequests = Set<String>()
    private var drawnKey: [Double] = []
    private var isTicking = false
    var isGuiding = false {
        didSet { link?.preferredFrameRateRange = Self.frameRate(guiding: isGuiding) }
    }

    func attach(to style: MLNStyle) {
        self.style = style
        images = []
        for id in [Self.badgeId, Self.arrowId] {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        }
        if let source = style.source(withIdentifier: Self.sourceId) { style.removeSource(source) }
        draw()
    }

    func show(_ drawing: TransitVehicleDrawing?) {
        guard drawing != self.drawing else { return }
        self.drawing = drawing
        guard let drawing else {
            tracks.clear()
            stopTicking()
            draw()
            return
        }
        for (key, coordinates) in drawing.shapes {
            let parts = key.split(separator: ":", maxSplits: 1).map(String.init)
            if parts.count == 2, !tracks.hasShape(feedId: parts[0], routeId: parts[1]) {
                tracks.addShape(feedId: parts[0], routeId: parts[1], coordinates: coordinates)
            }
        }
        let missing = tracks.update(drawing.vehicles, now: Self.nowMs, stops: drawing.stops)
        draw()
        if !UIAccessibility.isReduceMotionEnabled { startTicking() }
        fetchShapes(missing)
    }

    /// The vehicle whose badge is under a point, in a `hitSize` box.
    func vehicleId(at point: CGPoint, in mapView: MLNMapView, hitSize: CGFloat) -> String? {
        guard drawing != nil, style?.layer(withIdentifier: Self.badgeId) != nil else { return nil }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        return mapView.visibleFeatures(in: box, styleLayerIdentifiers: [Self.badgeId]).first?.attribute(forKey: "id") as? String
    }

    /// Related lines' vehicles snap to their own track from the fix after their shape lands.
    private func fetchShapes(_ missing: [(feedId: String, routeId: String)]) {
        for (feedId, routeId) in missing where shapeRequests.insert("\(feedId):\(routeId)").inserted {
            Task { [weak self] in
                guard let coordinates = await TransitVehiclesService.shape(feedId: feedId, routeId: routeId) else { return }
                self?.tracks.addShape(feedId: feedId, routeId: routeId, coordinates: coordinates)
            }
        }
    }

    private static var nowMs: Double { Date.now.timeIntervalSince1970 * 1000 }

    private func startTicking() {
        guard link == nil else { return }
        let link = CADisplayLink(target: Ticker(self), selector: #selector(Ticker.tick))
        link.preferredFrameRateRange = Self.frameRate(guiding: isGuiding)
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    private static func frameRate(guiding: Bool) -> CAFrameRateRange {
        guiding ? CAFrameRateRange(minimum: 10, maximum: 15, preferred: 15) : CAFrameRateRange(minimum: 15, maximum: 30, preferred: 30)
    }

    private func stopTicking() {
        link?.invalidate()
        link = nil
    }

    fileprivate func tick() {
        isTicking = true
        defer { isTicking = false }
        draw()
        if !tracks.isMoving(now: Self.nowMs) { stopTicking() }
    }

    private func draw() {
        guard let style else { return }
        let features = features(style)
        let key = features.flatMap { [$0.coordinate.latitude, $0.coordinate.longitude] }
        let shape = MLNShapeCollectionFeature(shapes: features)
        if let source = style.source(withIdentifier: Self.sourceId) as? MLNShapeSource {
            // A glide tick that moved nothing leaves the source alone.
            if key != drawnKey || !isTicking { source.shape = shape }
            drawnKey = key
            return
        }
        drawnKey = key
        guard !features.isEmpty else { return }
        let source = MLNShapeSource(identifier: Self.sourceId, shape: shape)
        style.addSource(source)

        let arrow = MLNSymbolStyleLayer(identifier: Self.arrowId, source: source)
        arrow.predicate = NSPredicate(format: "arrow == YES")
        arrow.iconImageName = NSExpression(forKeyPath: "arrowImage")
        arrow.iconRotation = NSExpression(forKeyPath: "bearing")
        arrow.iconRotationAlignment = NSExpression(forConstantValue: "map")
        arrow.iconScale = NSExpression(forKeyPath: "scale")
        arrow.iconOpacity = NSExpression(forKeyPath: "opacity")
        arrow.iconAllowsOverlap = NSExpression(forConstantValue: true)
        arrow.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        style.addLayer(arrow)

        let badge = MLNSymbolStyleLayer(identifier: Self.badgeId, source: source)
        badge.iconImageName = NSExpression(forKeyPath: "image")
        badge.iconScale = NSExpression(forKeyPath: "scale")
        badge.iconOpacity = NSExpression(forKeyPath: "opacity")
        badge.iconAllowsOverlap = NSExpression(forConstantValue: true)
        badge.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        badge.symbolSortKey = NSExpression(forKeyPath: "order")
        style.addLayer(badge)
    }

    private func features(_ style: MLNStyle) -> [MLNPointFeature] {
        guard let drawing else { return [] }
        let now = Self.nowMs
        let moving = UIAccessibility.isReduceMotionEnabled ? [:] : tracks.positions(now: now)
        return drawing.vehicles.map { vehicle in
            let hex = TravelMode.routeHex(vehicle.routeColor?.nilIfEmpty ?? "#007cbf")
            let glyph = RouteVehicleDot.symbol(RouteType.key(RouteType.Value(gtfs: vehicle.routeType)))
            let image = "veh-\(hex.dropFirst())-\(glyph)"
            let arrowImage = "veh-arrow-\(hex.dropFirst())"
            ensure(image, in: style) { Self.badge(color: hex, glyph: glyph) }
            ensure(arrowImage, in: style) { Self.wedge(color: hex) }
            let stale = vehicle.timestampMs.map { now - $0 > Self.staleMs } ?? true
            let selected = drawing.selected == vehicle.vehicleId
            let dimmed = drawing.selected != nil && !selected
            let feature = MLNPointFeature()
            let at = moving[vehicle.vehicleId] ?? vehicle.point
            feature.coordinate = CLLocationCoordinate2D(latitude: at.lat, longitude: at.lng)
            feature.attributes = [
                "id": vehicle.vehicleId, "image": image, "arrowImage": arrowImage,
                "arrow": vehicle.bearing != nil && !stale, "bearing": vehicle.bearing ?? 0,
                "scale": selected ? 1.3 : 1, "opacity": stale ? 0.4 : dimmed ? 0.35 : 1, "order": selected ? 1 : 0,
            ]
            return feature
        }
    }

    private func ensure(_ name: String, in style: MLNStyle, _ make: () -> UIImage) {
        guard !images.contains(name) else { return }
        style.setImage(make(), forName: name)
        images.insert(name)
    }

    /// The line's colour in a white ring, with its mode's glyph.
    private static func badge(color: String, glyph: String) -> UIImage {
        let size = CGSize(width: badgeSize, height: badgeSize)
        return UIGraphicsImageRenderer(size: size).image { context in
            let rect = CGRect(origin: .zero, size: size).insetBy(dx: 1, dy: 1)
            UIColor.white.setFill()
            context.cgContext.fillEllipse(in: rect)
            uiColor(color).setFill()
            context.cgContext.fillEllipse(in: rect.insetBy(dx: 2, dy: 2))
            let config = UIImage.SymbolConfiguration(pointSize: 11, weight: .semibold)
            if let symbol = UIImage(systemName: glyph, withConfiguration: config)?.withTintColor(.white, renderingMode: .alwaysOriginal) {
                symbol.draw(at: CGPoint(x: (size.width - symbol.size.width) / 2, y: (size.height - symbol.size.height) / 2))
            }
        }
    }

    /// A wedge just outside the badge's ring, pointing up, which the layer turns to the heading.
    private static func wedge(color: String) -> UIImage {
        let side: CGFloat = badgeSize + 10
        return UIGraphicsImageRenderer(size: CGSize(width: side, height: side)).image { context in
            let path = UIBezierPath()
            path.move(to: CGPoint(x: side / 2, y: 0.5))
            path.addLine(to: CGPoint(x: side / 2 + 6, y: 8))
            path.addLine(to: CGPoint(x: side / 2 - 6, y: 8))
            path.close()
            uiColor(color).setFill()
            UIColor.white.setStroke()
            path.lineWidth = 1.5
            path.stroke()
            path.fill()
            _ = context
        }
    }

    private static func uiColor(_ hex: String) -> UIColor {
        let css = CSSColor(hex) ?? CSSColor(red: 0, green: 0.49, blue: 0.75)
        return UIColor(red: css.red, green: css.green, blue: css.blue, alpha: 1)
    }
}

/// Holds the layers weakly, so the display link's strong target doesn't keep them alive.
private final class Ticker: NSObject {
    weak var layers: TransitVehicleLayers?

    init(_ layers: TransitVehicleLayers) { self.layers = layers }

    @MainActor @objc func tick() { layers?.tick() }
}
