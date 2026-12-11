import UIKit

/// The tool's dots, the centre crosshair, Measure's dashed guide and Circle's live preview, over the map. It doesn't
/// take touches; the map's recognizers decide what a touch on a dot does.
final class MapToolOverlay: UIView {
    static let hitSize: CGFloat = 44
    private static let dotSize: CGFloat = 16
    private static let innerSize: CGFloat = 8
    private static let arm: CGFloat = 12

    var onLayout: (() -> Void)?

    private let guide = CAShapeLayer()
    private let preview = CAShapeLayer()
    private let crosshairHalo = CAShapeLayer()
    private let crosshair = CAShapeLayer()
    private var dots: [MapToolsStore.Dot] = []
    private var dotLayers: [CALayer] = []
    private var elements: [UIAccessibilityElement] = []
    private var accent: (AccentColor, Bool)?
    private var colors = (primary: UIColor.systemBlue, firstInner: UIColor.white, otherOuter: UIColor.white)
    private var lastSize: CGSize = .zero

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        guide.strokeColor = UIColor(red: 0x6B / 255, green: 0x72 / 255, blue: 0x80 / 255, alpha: 1).cgColor
        guide.lineWidth = 2
        guide.lineDashPattern = [6, 5]
        guide.lineCap = .round
        guide.fillColor = nil
        preview.lineWidth = 3
        preview.lineJoin = .round
        crosshairHalo.lineWidth = 4
        crosshairHalo.lineCap = .round
        crosshair.lineWidth = 2
        crosshair.lineCap = .round
        crosshair.shadowColor = UIColor.black.cgColor
        crosshair.shadowOpacity = 0.35
        crosshair.shadowRadius = 1.5
        crosshair.shadowOffset = CGSize(width: 0, height: 1)
        let plus = UIBezierPath()
        plus.move(to: CGPoint(x: -Self.arm, y: 0))
        plus.addLine(to: CGPoint(x: Self.arm, y: 0))
        plus.move(to: CGPoint(x: 0, y: -Self.arm))
        plus.addLine(to: CGPoint(x: 0, y: Self.arm))
        crosshairHalo.path = plus.cgPath
        crosshair.path = plus.cgPath
        for sublayer in [preview, guide, crosshairHalo, crosshair] { layer.addSublayer(sublayer) }
        updateCrosshairColors()
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        guard bounds.size != lastSize else { return }
        lastSize = bounds.size
        onLayout?()
    }

    override func traitCollectionDidChange(_ previous: UITraitCollection?) {
        super.traitCollectionDidChange(previous)
        updateCrosshairColors()
    }

    private func updateCrosshairColors() {
        crosshairHalo.strokeColor = UIColor.systemBackground.resolvedColor(with: traitCollection).cgColor
        crosshair.strokeColor = UIColor.label.resolvedColor(with: traitCollection).cgColor
    }

    /// The accent's `primary-*` steps: the first dot is solid with a light centre, the others the reverse.
    func setAccent(_ color: AccentColor, dark: Bool) {
        guard accent.map({ $0.0 != color || $0.1 != dark }) ?? true else { return }
        accent = (color, dark)
        let hue = PaletteHue(rawValue: color.rawValue)
        let primary = hue?.shade(500) ?? color.primaryUIColor
        colors = (primary, hue?.shade(dark ? 950 : 50) ?? .white, hue?.shade(dark ? 700 : 50) ?? .white)
        preview.strokeColor = primary.cgColor
        preview.fillColor = primary.withAlphaComponent(0.18).cgColor
        dotLayers.enumerated().forEach { style($1, first: $0 == 0 && dots.first != .radiusEdge) }
    }

    func setDots(_ dots: [MapToolsStore.Dot], labels: [String], actions: [[UIAccessibilityCustomAction]]) {
        if dots != self.dots {
            self.dots = dots
            while dotLayers.count > dots.count { dotLayers.removeLast().removeFromSuperlayer() }
            while dotLayers.count < dots.count {
                let dot = Self.makeDot()
                layer.insertSublayer(dot, below: crosshairHalo)
                dotLayers.append(dot)
            }
            for (index, dot) in dotLayers.enumerated() { style(dot, first: index == 0 && dots[index] != .radiusEdge) }
        }
        elements = zip(labels, actions).map { label, actions in
            let element = UIAccessibilityElement(accessibilityContainer: self)
            element.accessibilityLabel = label
            element.accessibilityCustomActions = actions
            element.accessibilityTraits = .button
            return element
        }
        accessibilityElements = elements
    }

    func layout(dots points: [(MapToolsStore.Dot, CGPoint?)], held: MapToolsStore.Dot?, crosshair at: CGPoint?,
                guideFrom: CGPoint?, preview ring: [CGPoint]?) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        for (index, item) in points.enumerated() where index < dotLayers.count {
            let dot = dotLayers[index]
            dot.isHidden = item.1 == nil
            if let p = item.1 { dot.position = p }
            dot.setAffineTransform(item.0 == held ? CGAffineTransform(scaleX: 1.25, y: 1.25) : .identity)
            if index < elements.count, let p = item.1 {
                let size = Self.hitSize
                element(index).accessibilityFrameInContainerSpace = CGRect(x: p.x - size / 2, y: p.y - size / 2, width: size, height: size)
            }
        }
        crosshair.isHidden = at == nil
        crosshairHalo.isHidden = at == nil
        if let at {
            crosshair.position = at
            crosshairHalo.position = at
        }
        if let from = guideFrom, let to = at {
            let path = UIBezierPath()
            path.move(to: from)
            path.addLine(to: to)
            guide.path = path.cgPath
        } else {
            guide.path = nil
        }
        if let ring, ring.count > 2 {
            let path = UIBezierPath()
            path.move(to: ring[0])
            ring.dropFirst().forEach(path.addLine)
            path.close()
            preview.path = path.cgPath
        } else {
            preview.path = nil
        }
        CATransaction.commit()
    }

    private func element(_ index: Int) -> UIAccessibilityElement { elements[index] }

    private static func makeDot() -> CALayer {
        let outer = CALayer()
        outer.bounds = CGRect(x: 0, y: 0, width: dotSize, height: dotSize)
        outer.cornerRadius = dotSize / 2
        outer.shadowColor = UIColor.black.cgColor
        outer.shadowOpacity = 0.2
        outer.shadowRadius = 1
        outer.shadowOffset = CGSize(width: 0, height: 1)
        outer.shadowPath = UIBezierPath(ovalIn: outer.bounds).cgPath
        let inner = CALayer()
        inner.frame = CGRect(x: (dotSize - innerSize) / 2, y: (dotSize - innerSize) / 2, width: innerSize, height: innerSize)
        inner.cornerRadius = innerSize / 2
        outer.addSublayer(inner)
        return outer
    }

    private func style(_ dot: CALayer, first: Bool) {
        dot.backgroundColor = (first ? colors.primary : colors.otherOuter).cgColor
        dot.sublayers?.first?.backgroundColor = (first ? colors.firstInner : colors.primary).cgColor
    }
}
