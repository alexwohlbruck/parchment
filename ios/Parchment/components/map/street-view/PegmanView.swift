@preconcurrency import MapLibre
import UIKit

nonisolated final class PegmanAnnotation: MLNPointAnnotation {}

/// Street view's dot and view cone (`createPegmanLayers`), drawn over the map rather than in its style, so turning the
/// panorama only turns a layer: the cone in `#4285F4` at 0.2, the 6 pt dot with a 2 pt white ring, laid on the ground.
final class PegmanView: MLNAnnotationView {
    private static let blue = UIColor(red: 0x42 / 255, green: 0x85 / 255, blue: 0xF4 / 255, alpha: 1)

    private let plane = CALayer()
    private let cone = CAShapeLayer()
    private let dot = CAShapeLayer()
    private var drawn: (radius: Double, fov: Double)?
    private var placed: (angle: Double, pitch: Double)?

    init(annotation: PegmanAnnotation) {
        super.init(annotation: annotation, reuseIdentifier: nil)
        isUserInteractionEnabled = false
        isAccessibilityElement = false
        cone.fillColor = Self.blue.withAlphaComponent(0.2).cgColor
        dot.path = UIBezierPath(ovalIn: CGRect(x: -7, y: -7, width: 14, height: 14)).cgPath
        dot.fillColor = Self.blue.cgColor
        dot.strokeColor = UIColor.white.cgColor
        dot.lineWidth = 2
        plane.addSublayer(cone)
        plane.addSublayer(dot)
        layer.addSublayer(plane)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    /// Lays the cone against the camera, redrawing its path only when its size or width changes.
    func show(_ pegman: Pegman, mapBearing: Double, pitch: Double, metresPerPoint: Double) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        defer { CATransaction.commit() }
        let radius = PegmanShape.radiusPoints(metresPerPoint: metresPerPoint)
        if drawn.map({ abs($0.radius - radius) >= 0.5 || abs($0.fov - pegman.fov) >= 0.1 }) ?? true {
            let side = ceil(radius * 2) + 16
            frame = CGRect(x: 0, y: 0, width: side, height: side)
            plane.frame = bounds
            let mid = CGPoint(x: side / 2, y: side / 2)
            cone.position = mid
            dot.position = mid
            let half = pegman.fov / 2 * .pi / 180
            let path = UIBezierPath()
            path.move(to: .zero)
            path.addArc(withCenter: .zero, radius: radius, startAngle: -.pi / 2 - half, endAngle: -.pi / 2 + half, clockwise: true)
            path.close()
            cone.path = path.cgPath
            drawn = (radius, pegman.fov)
            placed = nil
        }
        let angle = PegmanShape.screenAngle(bearing: pegman.bearing, mapBearing: mapBearing)
        guard placed.map({ abs($0.angle - angle) >= 0.25 || abs($0.pitch - pitch) >= 0.25 }) ?? true else { return }
        var t = CATransform3DIdentity
        t.m34 = -1 / 600
        plane.transform = CATransform3DRotate(t, pitch * .pi / 180, 1, 0, 0)
        cone.setAffineTransform(CGAffineTransform(rotationAngle: angle * .pi / 180))
        placed = (angle, pitch)
    }
}
