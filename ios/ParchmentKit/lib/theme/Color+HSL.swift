import SwiftUI

extension UIColor {
    /// Takes the web theme's `hsl()` channels as written: hue in degrees, saturation and lightness in percent.
    public convenience init(hue: Double, saturation: Double, lightness: Double) {
        let (r, g, b) = hslToRGB(hue: hue, saturation: saturation / 100, lightness: lightness / 100)
        self.init(red: r, green: g, blue: b, alpha: 1)
    }

    public convenience init(hex: UInt32) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255,
            alpha: 1
        )
    }

    public convenience init(css color: CSSColor) {
        self.init(red: color.red, green: color.green, blue: color.blue, alpha: color.alpha)
    }
}

extension Color {
    #if os(watchOS)
    /// The watch is always dark.
    public init(light: UIColor, dark: UIColor) {
        self.init(uiColor: dark)
    }
    #else
    public init(light: UIColor, dark: UIColor) {
        self.init(uiColor: UIColor { @Sendable traits in traits.userInterfaceStyle == .dark ? dark : light })
    }
    #endif
}

public nonisolated func hslToRGB(hue: Double, saturation: Double, lightness: Double) -> (Double, Double, Double) {
    let chroma = (1 - abs(2 * lightness - 1)) * saturation
    let sector = (hue.truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360) / 60
    let x = chroma * (1 - abs(sector.truncatingRemainder(dividingBy: 2) - 1))
    let m = lightness - chroma / 2
    let (r, g, b): (Double, Double, Double) = switch sector {
    case ..<1: (chroma, x, 0)
    case ..<2: (x, chroma, 0)
    case ..<3: (0, chroma, x)
    case ..<4: (0, x, chroma)
    case ..<5: (x, 0, chroma)
    default: (chroma, 0, x)
    }
    return (r + m, g + m, b + m)
}
