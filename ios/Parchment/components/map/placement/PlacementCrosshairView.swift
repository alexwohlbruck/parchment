import UIKit

/// The fixed plus a touch-placed point aims with (`MapCrosshair.vue`): label-coloured over a background-coloured halo,
/// so it reads on any map. It never takes touches.
final class PlacementCrosshairView: UIView {
    private static let arm: CGFloat = 12

    private let halo = CAShapeLayer()
    private let cross = CAShapeLayer()

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        halo.lineWidth = 4
        halo.lineCap = .round
        cross.lineWidth = 2
        cross.lineCap = .round
        cross.shadowColor = UIColor.black.cgColor
        cross.shadowOpacity = 0.35
        cross.shadowRadius = 1.5
        cross.shadowOffset = CGSize(width: 0, height: 1)
        let plus = UIBezierPath()
        plus.move(to: CGPoint(x: -Self.arm, y: 0))
        plus.addLine(to: CGPoint(x: Self.arm, y: 0))
        plus.move(to: CGPoint(x: 0, y: -Self.arm))
        plus.addLine(to: CGPoint(x: 0, y: Self.arm))
        halo.path = plus.cgPath
        cross.path = plus.cgPath
        layer.addSublayer(halo)
        layer.addSublayer(cross)
        show(at: nil)
        updateColors()
        registerForTraitChanges([UITraitUserInterfaceStyle.self]) { (view: Self, _) in view.updateColors() }
    }

    required init?(coder: NSCoder) { fatalError() }

    /// Centres the plus on a point in this view, or hides it.
    func show(at point: CGPoint?) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        halo.isHidden = point == nil
        cross.isHidden = point == nil
        if let point {
            halo.position = point
            cross.position = point
        }
        CATransaction.commit()
    }

    private func updateColors() {
        halo.strokeColor = UIColor.systemBackground.resolvedColor(with: traitCollection).cgColor
        cross.strokeColor = UIColor.label.resolvedColor(with: traitCollection).cgColor
    }
}
