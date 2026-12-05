import SwiftUI

/// The web palette's named hues (`lib/color/palette.ts`), for decorative icon tiles.
enum ThemeColor {
    case parchment, cobalt, forest, coral, iris, magenta, amber

    private var swatch: (light: UInt32, base: UInt32, dark: UInt32) {
        switch self {
        case .parchment: (0xDEC8A6, 0xA18559, 0x654F2C)
        case .cobalt: (0x51C9FF, 0x0089E9, 0x00519E)
        case .forest: (0xA3C095, 0x5A7E47, 0x314D21)
        case .coral: (0xFF9C75, 0xD84A00, 0x8F1900)
        case .iris: (0xE89CF9, 0xB24DC8, 0x731F85)
        case .magenta: (0xFF90DF, 0xCE35A8, 0x88006C)
        case .amber: (0xFDA85D, 0xCA5D00, 0x852E00)
        }
    }

    var base: Color { Color(uiColor: UIColor(hex: swatch.base)) }

    /// Ghost tiles: the 700 shade on light, 300 on dark, over a faint wash of the base.
    var ghostForeground: Color {
        Color(light: UIColor(hex: swatch.dark), dark: UIColor(hex: swatch.light))
    }

    var ghostBackground: Color {
        let base = UIColor(hex: swatch.base)
        return Color(light: base.withAlphaComponent(0.1), dark: base.withAlphaComponent(0.2))
    }
}
