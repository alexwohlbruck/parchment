@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// Where guidance's arrow is drawn this frame: the engine's puck, the facing bearing (nil while unknown), the vehicle
/// colour, whether the position is dead-reckoned, and the metres it rides above the ground on a bridge deck.
struct NavigationMarkerPose: Equatable {
    var position: Coordinates
    var heading: Double?
    var color: String
    var estimated: Bool
    var lift: Double = 0
    var routeMeasure: Double?
}

nonisolated final class NavigationMarkerAnnotation: MLNPointAnnotation {}

/// The web's `UserLocationMarker.vue` in navigation mode: a white disc, the vehicle colour and an arrow in its ink,
/// laid on the map and turned to the facing heading. It fades to a plain dot while the heading is unknown, and to a
/// greyed arrow inside a breathing halo while the position is estimated.
final class NavigationMarkerView: MLNAnnotationView {
    private static let size: CGFloat = 72
    private static let fade: CFTimeInterval = 0.3

    private let plane = CALayer()
    private let halo = CALayer()
    private let arrow = CALayer()
    private let disc = CAShapeLayer()
    private let fill = CAShapeLayer()
    private let glyph = CAShapeLayer()
    private let dot = CALayer()
    private var style: (color: String, estimated: Bool)?
    private var placed: (heading: Double?, angle: Double, pitch: Double)?

    init(annotation: NavigationMarkerAnnotation) {
        super.init(annotation: annotation, reuseIdentifier: nil)
        frame = CGRect(x: 0, y: 0, width: Self.size, height: Self.size)
        isUserInteractionEnabled = false
        isAccessibilityElement = false
        let mid = CGPoint(x: Self.size / 2, y: Self.size / 2)

        plane.frame = bounds
        halo.bounds = CGRect(x: 0, y: 0, width: 72, height: 72)
        halo.position = mid
        halo.cornerRadius = 36
        halo.opacity = 0.16
        halo.isHidden = true

        arrow.bounds = CGRect(x: 0, y: 0, width: 46, height: 46)
        arrow.position = mid
        disc.path = UIBezierPath(ovalIn: CGRect(x: 3, y: 3, width: 40, height: 40)).cgPath
        disc.fillColor = UIColor.white.cgColor
        fill.path = UIBezierPath(ovalIn: CGRect(x: 6.5, y: 6.5, width: 33, height: 33)).cgPath
        let path = UIBezierPath()
        path.move(to: CGPoint(x: 23, y: 10.5))
        path.addLine(to: CGPoint(x: 31.5, y: 32))
        path.addLine(to: CGPoint(x: 23, y: 27.2))
        path.addLine(to: CGPoint(x: 14.5, y: 32))
        path.close()
        glyph.path = path.cgPath
        glyph.lineWidth = 1.5
        glyph.lineJoin = .round
        for sub in [disc, fill, glyph] { arrow.addSublayer(sub) }
        arrow.shadowColor = UIColor.black.cgColor

        dot.bounds = CGRect(x: 0, y: 0, width: 20, height: 20)
        dot.position = mid
        dot.cornerRadius = 10
        dot.borderWidth = 3
        dot.borderColor = UIColor.white.cgColor
        dot.shadowColor = UIColor.black.cgColor
        dot.shadowOpacity = 0.3
        dot.shadowRadius = 2.5
        dot.shadowOffset = CGSize(width: 0, height: 2)

        for sub in [halo, arrow, dot] { plane.addSublayer(sub) }
        layer.addSublayer(plane)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    /// Applies the pose against the camera, touching layers only when what shows changes.
    func show(_ pose: NavigationMarkerPose, mapBearing: Double, pitch: Double, metresPerPoint: Double) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        let up = DeckLift.pixels(pose.lift, metresPerPoint: metresPerPoint, pitch: pitch)
        if abs(centerOffset.dy + up) >= 0.25 { centerOffset = CGVector(dx: 0, dy: -up) }
        restyle(color: pose.color, estimated: pose.estimated)
        let angle = (pose.heading ?? 0) - mapBearing
        if placed.map({ ($0.heading == nil) != (pose.heading == nil) }) ?? true { fadeHeading(known: pose.heading != nil, estimated: pose.estimated) }
        if placed.map({ abs($0.angle - angle) >= 0.5 || abs($0.pitch - pitch) >= 0.5 }) ?? true {
            var t = CATransform3DIdentity
            t.m34 = -1 / 600
            t = CATransform3DRotate(t, pitch * .pi / 180, 1, 0, 0)
            plane.transform = t
            arrow.setAffineTransform(CGAffineTransform(rotationAngle: angle * .pi / 180))
            placed = (pose.heading, angle, pitch)
        } else {
            placed?.heading = pose.heading
        }
        CATransaction.commit()
    }

    private func restyle(color hex: String, estimated: Bool) {
        guard style.map({ $0.color != hex || $0.estimated != estimated }) ?? true else { return }
        let wasEstimated = style?.estimated
        style = (hex, estimated)
        let base = CSSColor(hex) ?? CSSColor(red: 0, green: 0.48, blue: 1)
        let inkHex = VehicleIndicators.inkOn(hex)
        let ink = CSSColor(inkHex) ?? CSSColor(red: 1, green: 1, blue: 1)
        let shown = { (c: CSSColor) in estimated ? Saturate.apply(c, amount: 0.4) : c }
        let ui = { (c: CSSColor) in UIColor(red: c.red, green: c.green, blue: c.blue, alpha: 1).cgColor }
        fill.fillColor = ui(shown(base))
        glyph.fillColor = ui(shown(ink))
        glyph.strokeColor = ui(shown(ink))
        dot.backgroundColor = ui(base)
        halo.backgroundColor = ui(base)
        arrow.shadowOpacity = estimated ? 0.2 : 0.3
        arrow.shadowRadius = estimated ? 2 : 2.5
        arrow.shadowOffset = CGSize(width: 0, height: estimated ? 2 : 3)
        halo.isHidden = !estimated
        if estimated { breathe() } else { halo.removeAnimation(forKey: "breathe") }
        if wasEstimated != nil, wasEstimated != estimated { fadeHeading(known: placed?.heading != nil, estimated: estimated) }
    }

    private func breathe() {
        let scale = CABasicAnimation(keyPath: "transform.scale")
        scale.fromValue = 0.85
        scale.toValue = 1.1
        scale.duration = 1.5
        scale.autoreverses = true
        scale.repeatCount = .infinity
        scale.timingFunction = CAMediaTimingFunction(name: .easeInEaseOut)
        halo.add(scale, forKey: "breathe")
    }

    /// The arrow and the dot cross-fade on the heading's opacity, both at 55 % while estimated.
    private func fadeHeading(known: Bool, estimated: Bool) {
        let scale: Float = estimated ? 0.55 : 1
        CATransaction.setDisableActions(false)
        CATransaction.setAnimationDuration(Self.fade)
        arrow.opacity = (known ? 1 : 0) * scale
        dot.opacity = (known ? 0 : 1) * scale
        CATransaction.setDisableActions(true)
    }
}
