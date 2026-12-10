@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// What the map context menu drops: the pin and whether it falls into place.
struct ContextMenuPinDrawing: Equatable {
    var point: Coordinates
    var drops: Bool
}

/// The dropped pin under the map's context menu: the open place's `selected-poi` teardrop, above every layer, falling
/// 24 pt into place with a slight overshoot.
@MainActor
final class ContextMenuPin: NSObject {
    private static let id = "context-menu-pin"
    private static let tipOffset = CGVector(dx: 0, dy: 41 - 34.8)
    private static let duration: CFTimeInterval = 0.3
    private static let fadeIn: CFTimeInterval = 0.1
    private static let lift: Double = 24

    private weak var style: MLNStyle?
    private var drawing: ContextMenuPinDrawing?
    private var link: CADisplayLink?
    private var start: CFTimeInterval = 0

    func attach(to style: MLNStyle) {
        self.style = style
        draw(animated: false)
    }

    func show(_ drawing: ContextMenuPinDrawing?) {
        guard drawing != self.drawing else { return }
        self.drawing = drawing
        draw(animated: drawing?.drops == true && !UIAccessibility.isReduceMotionEnabled)
    }

    private func draw(animated: Bool) {
        stop()
        guard let style else { return }
        let feature = drawing.map { drawing -> MLNPointFeature in
            let point = MLNPointFeature()
            point.coordinate = CLLocationCoordinate2D(latitude: drawing.point.lat, longitude: drawing.point.lng)
            return point
        }
        if let source = style.source(withIdentifier: Self.id) as? MLNShapeSource {
            source.shape = feature
        } else {
            style.addSource(MLNShapeSource(identifier: Self.id, shape: feature))
        }
        if let layer = style.layer(withIdentifier: Self.id), style.layers.last != layer { style.removeLayer(layer) }
        let layer = (style.layer(withIdentifier: Self.id) as? MLNSymbolStyleLayer) ?? addLayer(to: style)
        guard let layer else { return }
        place(layer, progress: animated ? 0 : 1)
        guard animated else { return }
        start = CACurrentMediaTime()
        let link = CADisplayLink(target: self, selector: #selector(step))
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    private func addLayer(to style: MLNStyle) -> MLNSymbolStyleLayer? {
        guard let source = style.source(withIdentifier: Self.id) else { return nil }
        let pin = MLNSymbolStyleLayer(identifier: Self.id, source: source)
        pin.iconImageName = NSExpression(forConstantValue: SelectedPlaceLayers.pinImage)
        pin.iconAnchor = NSExpression(forConstantValue: "bottom")
        pin.iconOffset = NSExpression(forConstantValue: NSValue(cgVector: Self.tipOffset))
        pin.iconAllowsOverlap = NSExpression(forConstantValue: true)
        pin.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        style.addLayer(pin)
        return pin
    }

    @objc private func step() {
        let t = CACurrentMediaTime() - start
        guard let layer = style?.layer(withIdentifier: Self.id) as? MLNSymbolStyleLayer, t < Self.duration else {
            if let layer = style?.layer(withIdentifier: Self.id) as? MLNSymbolStyleLayer { place(layer, progress: 1) }
            return stop()
        }
        place(layer, progress: t)
    }

    /// `progress` is seconds into the drop, or 1 for settled.
    private func place(_ layer: MLNSymbolStyleLayer, progress t: CFTimeInterval) {
        let settled = t >= Self.duration
        let fall = settled ? 0 : -Self.lift * Self.spring(t / Self.duration)
        layer.iconTranslation = NSExpression(forConstantValue: NSValue(cgVector: CGVector(dx: 0, dy: fall)))
        layer.iconOpacity = NSExpression(forConstantValue: settled ? 1 : min(1, t / Self.fadeIn))
    }

    /// How far is left to fall, 1 → 0, as an underdamped spring (damping about 0.6) that overshoots slightly.
    static func spring(_ x: Double) -> Double {
        let damping = 0.6, omega = 2 * Double.pi * 1.6
        let decay = exp(-damping * omega * x * 0.55)
        return decay * cos(omega * x * sqrt(1 - damping * damping) * 0.55)
    }

    private func stop() {
        link?.invalidate()
        link = nil
    }
}
