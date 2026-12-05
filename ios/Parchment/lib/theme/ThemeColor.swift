import SwiftUI

/// The web palette's named hues (`lib/color/palette.ts`), for decorative icon tiles.
enum ThemeColor {
    case parchment, cobalt, sky, teal, forest, coral, iris, violet, indigo, magenta, amber

    private var swatch: (light: UInt32, base: UInt32, dark: UInt32) {
        switch self {
        case .parchment: (0xDEC8A6, 0xA18559, 0x654F2C)
        case .cobalt: (0x51C9FF, 0x0089E9, 0x00519E)
        case .sky: (0x52CFF3, 0x0093C1, 0x005B7F)
        case .teal: (0x5ED3D3, 0x00989A, 0x005F61)
        case .forest: (0xA3C095, 0x5A7E47, 0x314D21)
        case .coral: (0xFF9C75, 0xD84A00, 0x8F1900)
        case .iris: (0xE89CF9, 0xB24DC8, 0x731F85)
        case .violet: (0xB4AEFF, 0x7965F0, 0x4934A3)
        case .indigo: (0xA5B6FF, 0x6471E9, 0x393E9E)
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
