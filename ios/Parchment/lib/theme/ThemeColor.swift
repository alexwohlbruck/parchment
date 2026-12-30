import ParchmentKit
import SwiftUI

/// The web's `ThemeColor` (`lib/color/theme-color.ts`): a palette hue, or the app's accent.
enum ThemeColor: String, CaseIterable, Sendable {
    case parchment, ink, compass, coral, amber, peach, citrine, olive, forest, moss, teal, sky, cobalt, periwinkle, indigo, violet, iris, magenta, primary

    /// A stored value; one the app no longer offers draws as cobalt, as on the web.
    init(stored: String?) {
        self = stored.flatMap(Self.init(rawValue:)) ?? .cobalt
    }

    var hue: PaletteHue? { PaletteHue(rawValue: rawValue) }

    /// Background shade 200 and glyph 800, swapped in dark mode.
    var solid: (background: Color, foreground: Color) {
        guard let hue else { return accentTile }
        return (
            Color(light: hue.shade(200), dark: hue.shade(800)),
            Color(light: hue.shade(800), dark: hue.shade(200))
        )
    }

    /// Shade 500 at 10 % (20 % dark) behind glyph 700 (300 dark).
    var ghost: (background: Color, foreground: Color) {
        guard let hue else { return accentTile }
        let wash = hue.shade(500)
        return (
            Color(light: wash.withAlphaComponent(0.1), dark: wash.withAlphaComponent(0.2)),
            Color(light: hue.shade(700), dark: hue.shade(300))
        )
    }

    private var accentTile: (background: Color, foreground: Color) {
        let accent = Theme.primaryUIColor
        return (
            Color(uiColor: UIColor { @Sendable traits in accent.resolvedColor(with: traits).withAlphaComponent(traits.userInterfaceStyle == .dark ? 0.2 : 0.1) }),
            Theme.primary
        )
    }
}

extension PaletteHue {
    func shade(_ shade: Int) -> UIColor {
        let argb = ramp[Self.shades.firstIndex(of: shade)!]
        return UIColor(hex: argb & 0xFFFFFF)
    }
}

extension ThemeColor {
    /// A stored colour as a theme colour, or as the hex or CSS literal an older row holds. A name the app doesn't
    /// offer draws as cobalt, as on the web.
    static func resolve(_ stored: String) -> (theme: ThemeColor, literal: String?) {
        if let theme = ThemeColor(rawValue: stored) { return (theme, nil) }
        return (.cobalt, isLiteral(stored) ? stored : nil)
    }

    static func isLiteral(_ color: String) -> Bool { color.hasPrefix("#") || color.contains("(") }

    /// A stored colour as a literal for map paint: a theme name's 500 shade, or the literal itself (`themeColorToHex`).
    static func hex(_ color: String?, fallback: String = "#F43F5E") -> String {
        guard let color, !color.isEmpty else { return fallback }
        if isLiteral(color) { return color }
        if color == "primary" {
            return Theme.primaryUIColor.resolvedColor(with: UITraitCollection(userInterfaceStyle: .light)).hexString
        }
        guard let hue = ThemeColor(rawValue: color)?.hue else { return fallback }
        return hue.shade(500).hexString
    }
}

extension UIColor {
    /// `#RRGGBB`, as the map's paint takes it.
    var hexString: String {
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        return String(format: "#%02X%02X%02X", Int((red * 255).rounded()), Int((green * 255).rounded()), Int((blue * 255).rounded()))
    }
}
