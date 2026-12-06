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
            Color(uiColor: UIColor { accent.resolvedColor(with: $0).withAlphaComponent($0.userInterfaceStyle == .dark ? 0.2 : 0.1) }),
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
