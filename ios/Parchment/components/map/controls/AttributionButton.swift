import UIKit

/// The engine's attribution button as a glass disc beside the other map controls, the same control as Android's disc.
/// The engine's info-type button ignores a `UIButton.Configuration`, so its own glyph is blanked under a glass view.
enum AttributionButton {
    static let size: CGFloat = 32

    static func style(_ button: UIButton) {
        for state in [UIControl.State.normal, .highlighted] {
            button.setImage(UIImage(), for: state)
        }
        let glyph = UIImageView(image: UIImage(systemName: "info", withConfiguration: UIImage.SymbolConfiguration(pointSize: 13, weight: .semibold)))
        glyph.tintColor = .label
        glyph.translatesAutoresizingMaskIntoConstraints = false
        let glass = UIVisualEffectView(effect: UIGlassEffect(style: .regular))
        glass.contentView.addSubview(glyph)
        glass.isUserInteractionEnabled = false
        glass.cornerConfiguration = .capsule()
        glass.translatesAutoresizingMaskIntoConstraints = false
        button.insertSubview(glass, at: 0)
        button.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            button.widthAnchor.constraint(equalToConstant: size),
            button.heightAnchor.constraint(equalToConstant: size),
            glass.leadingAnchor.constraint(equalTo: button.leadingAnchor),
            glass.trailingAnchor.constraint(equalTo: button.trailingAnchor),
            glass.topAnchor.constraint(equalTo: button.topAnchor),
            glass.bottomAnchor.constraint(equalTo: button.bottomAnchor),
            glyph.centerXAnchor.constraint(equalTo: glass.contentView.centerXAnchor),
            glyph.centerYAnchor.constraint(equalTo: glass.contentView.centerYAnchor),
        ])
    }
}
