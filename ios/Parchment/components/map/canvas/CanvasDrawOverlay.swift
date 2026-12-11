import ParchmentKit
import UIKit

/// `useDrawOverlay`: everything not yet in the style, painted over the map: the shape being drawn, its dashed
/// closing guide, the handles, a mark being moved and a stroke being drawn. It takes no touches and is re-projected
/// on every camera frame, so nothing that follows a finger goes through the style.
final class CanvasDrawOverlay: UIView {
    struct Handle: Equatable {
        enum Kind: Equatable { case vertex, midpoint }
        var position: [Double]
        var kind: Kind
        var held = false
        /// The first point of a polygon that a tap would close.
        var ringed = false
    }

    struct Scene {
        /// The draft or a mark being moved, drawn in its own style.
        var shape: CanvasAnnotation?
        var guide: [[Double]]?
        var handles: [Handle] = []
        var color: String = "#3b82f6"
        var pending = false
    }

    typealias Project = ([Double]) -> CGPoint?

    private static let segment: CGFloat = 24
    private static let maxSegments = 48
    static let vertexSize: CGFloat = 9
    static let heldSize: CGFloat = 14
    static let midpointSize: CGFloat = 6

    private let fill = CAShapeLayer()
    private let stroke = CAShapeLayer()
    private let guide = CAShapeLayer()
    private let pin = CAShapeLayer()
    private let text = CATextLayer()
    private let midpoints = CAShapeLayer()
    private let vertices = CAShapeLayer()
    private let ring = CAShapeLayer()

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        guide.strokeColor = UIColor(red: 0x6B / 255, green: 0x72 / 255, blue: 0x80 / 255, alpha: 1).cgColor
        guide.lineWidth = 2
        guide.lineDashPattern = [6, 5]
        guide.fillColor = nil
        stroke.fillColor = nil
        stroke.lineJoin = .round
        pin.lineWidth = 2
        pin.strokeColor = UIColor.white.cgColor
        text.contentsScale = UIScreen.main.scale
        text.alignmentMode = .center
        text.isWrapped = true
        midpoints.fillColor = UIColor.white.withAlphaComponent(0.9).cgColor
        midpoints.lineWidth = 1.5
        vertices.fillColor = UIColor.white.cgColor
        vertices.lineWidth = 2
        ring.fillColor = nil
        ring.lineWidth = 2
        for sublayer in [fill, stroke, guide, pin, text, midpoints, vertices, ring] {
            sublayer.actions = ["position": NSNull(), "bounds": NSNull(), "path": NSNull(), "contents": NSNull(), "opacity": NSNull()]
            layer.addSublayer(sublayer)
        }
        for shadowed in [vertices, midpoints] {
            shadowed.shadowColor = UIColor.black.cgColor
            shadowed.shadowOpacity = 0.25
            shadowed.shadowRadius = 1
            shadowed.shadowOffset = CGSize(width: 0, height: 0.5)
        }
    }

    required init?(coder: NSCoder) { fatalError() }

    /// Projects the scene and repaints it; called on every camera and drag frame.
    func render(_ scene: Scene, project: Project) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        defer { CATransaction.commit() }
        paintShape(scene, project: project)
        if let points = scene.guide.map({ $0.compactMap(project) }), points.count >= 2 {
            let path = UIBezierPath()
            path.move(to: points[0])
            points.dropFirst().forEach(path.addLine)
            guide.path = path.cgPath
        } else {
            guide.path = nil
        }
        let color = UIColor(css: CSSColor(scene.color) ?? CSSColor("#3b82f6")!).cgColor
        let vertexPath = UIBezierPath(), midpointPath = UIBezierPath(), ringPath = UIBezierPath()
        for handle in scene.handles {
            guard let p = project(handle.position) else { continue }
            switch handle.kind {
            case .midpoint:
                midpointPath.append(Self.dot(p, Self.midpointSize))
            case .vertex:
                vertexPath.append(Self.dot(p, handle.held ? Self.heldSize : Self.vertexSize))
                if handle.ringed { ringPath.append(Self.dot(p, Self.heldSize + 8)) }
            }
        }
        vertices.path = vertexPath.cgPath
        vertices.strokeColor = color
        midpoints.path = midpointPath.cgPath
        midpoints.strokeColor = color
        ring.path = ringPath.cgPath
        ring.strokeColor = color
    }

    private static func dot(_ center: CGPoint, _ size: CGFloat) -> UIBezierPath {
        UIBezierPath(ovalIn: CGRect(x: center.x - size / 2, y: center.y - size / 2, width: size, height: size))
    }

    private func paintShape(_ scene: Scene, project: Project) {
        fill.path = nil
        stroke.path = nil
        pin.path = nil
        text.isHidden = true
        guard let annotation = scene.shape, let feature = AnnotationFeatures.feature(annotation, color: { ThemeColor.hex($0) }),
              let geometry = feature["geometry"], let type = geometry["type"]?.stringValue else { return }
        let style = AnnotationStyle.resolve(annotation, color: { ThemeColor.hex($0) })
        let color = UIColor(css: CSSColor(ThemeColor.hex(annotation.color ?? AnnotationStyle.defaultColor)) ?? CSSColor("#3b82f6")!)
        let dim: Float = scene.pending ? 0.5 : 1
        let coordinates = geometry["coordinates"]
        switch type {
        case "Point":
            guard let p = coordinates?.arrayValue?.compactMap(\.numberValue), let point = project(p) else { return }
            if annotation.tool.isText {
                paintText(annotation, at: point)
            } else {
                let radius = style.markerSize
                pin.path = UIBezierPath(ovalIn: CGRect(x: point.x - radius, y: point.y - radius, width: radius * 2, height: radius * 2)).cgPath
                pin.fillColor = color.cgColor
                pin.opacity = dim
            }
        case "LineString":
            let line = (coordinates?.arrayValue ?? []).compactMap { $0.arrayValue?.compactMap(\.numberValue) }
            stroke.path = path([line], closed: false, project: project).cgPath
        case "Polygon":
            let rings = (coordinates?.arrayValue ?? []).map { ($0.arrayValue ?? []).compactMap { $0.arrayValue?.compactMap(\.numberValue) } }
            let shape = path(rings, closed: true, project: project).cgPath
            fill.path = shape
            fill.fillRule = .evenOdd
            fill.fillColor = UIColor(css: CSSColor(style.fillColor) ?? CSSColor("#3b82f6")!).withAlphaComponent(style.fillOpacity).cgColor
            fill.opacity = dim
            stroke.path = shape
        default:
            return
        }
        let width = CGFloat(style.strokeWidth)
        stroke.lineWidth = width
        stroke.strokeColor = color.withAlphaComponent(style.strokeOpacity).cgColor
        stroke.lineCap = style.strokeCap == "butt" ? .butt : style.strokeCap == "square" ? .square : .round
        stroke.lineDashPattern = switch style.strokeStyle {
        case "dashed": [NSNumber(value: Double(width * 2)), NSNumber(value: Double(width * 1.5))]
        case "dotted": [NSNumber(value: Double(width * 0.2)), NSNumber(value: Double(width * 1.8))]
        default: nil
        }
        stroke.opacity = dim
    }

    private func paintText(_ annotation: CanvasAnnotation, at point: CGPoint) {
        let paint = AnnotationText.paint(annotation, color: { ThemeColor.hex($0) }, dark: traitCollection.userInterfaceStyle == .dark)
        let size = AnnotationStyle.resolve(annotation).labelSize
        let font = UIFont.systemFont(ofSize: size, weight: .medium)
        let string = NSAttributedString(string: annotation.label ?? "", attributes: [
            .font: font, .foregroundColor: UIColor(css: CSSColor(paint.textColor) ?? CSSColor("#1f2937")!),
        ])
        let bounds = string.boundingRect(with: CGSize(width: 240, height: 400), options: .usesLineFragmentOrigin, context: nil).integral
        text.string = string
        text.bounds = CGRect(x: 0, y: 0, width: bounds.width + 12, height: bounds.height + 8)
        text.position = point
        text.backgroundColor = paint.plate.flatMap { CSSColor($0.fill) }.map { UIColor(css: $0).cgColor }
        text.cornerRadius = 6
        text.isHidden = false
    }

    /// Rings as screen paths, long edges split along their Mercator line so they stay true under pitch.
    private func path(_ rings: [[[Double]]], closed: Bool, project: Project) -> UIBezierPath {
        let path = UIBezierPath()
        for ring in rings where ring.count >= 2 {
            var started = false
            var previous: (coordinate: [Double], point: CGPoint)?
            for coordinate in ring {
                guard let point = project(coordinate) else { started = false; previous = nil; continue }
                if let previous, ring.count < 200 {
                    let span = hypot(point.x - previous.point.x, point.y - previous.point.y)
                    let steps = min(Self.maxSegments, max(1, Int((span / Self.segment).rounded(.up))))
                    if steps > 1 {
                        for step in 1..<steps {
                            let t = Double(step) / Double(steps)
                            if let mid = project(AnnotationGeometry.mercatorLerp(previous.coordinate, coordinate, t)) { path.addLine(to: mid) }
                        }
                    }
                }
                if started { path.addLine(to: point) } else { path.move(to: point); started = true }
                previous = (coordinate, point)
            }
            if closed { path.close() }
        }
        return path
    }
}
