import ParchmentKit
import SwiftUI

/// The app's tint, from the chosen accent (09b). Surfaces come from system materials instead.
enum Theme {
    static var primaryUIColor: UIColor { ThemeStore.shared.accentColor.primaryUIColor }

    static var primary: Color { Color(uiColor: primaryUIColor) }

    /// Text and symbols on an accent fill.
    static var primaryForeground: Color { Color(uiColor: ThemeStore.shared.accentColor.primaryForegroundUIColor) }
}

extension AccentColor {
    /// A stored value; an unknown one falls back to the default, as on the web.
    init(stored: String?) {
        self = stored.flatMap(Self.init(rawValue:)) ?? .default
    }

    var primaryUIColor: UIColor {
        let light = UIColor(hex: light.primary & 0xFFFFFF)
        let dark = UIColor(hex: dark.primary & 0xFFFFFF)
        let lightHigh = UIColor(hex: highContrastPrimary(dark: false))
        let darkHigh = UIColor(hex: highContrastPrimary(dark: true))
        // SwiftUI resolves dynamic colours off the main thread too.
        return UIColor { @Sendable traits in
            let high = traits.accessibilityContrast == .high
            return traits.userInterfaceStyle == .dark ? (high ? darkHigh : dark) : (high ? lightHigh : light)
        }
    }

    /// Under Increase Contrast the tint is used as text on the system background, so it's raised to 4.5:1 there.
    func highContrastPrimary(dark: Bool) -> UInt32 {
        let tokens = dark ? self.dark : light
        return Contrast.raised(tokens.primary & 0xFFFFFF, against: dark ? 0x000000 : 0xFFFFFF, minimum: 4.5)
    }

    var primaryForegroundUIColor: UIColor {
        let light = UIColor(hex: light.primaryForeground & 0xFFFFFF)
        let dark = UIColor(hex: dark.primaryForeground & 0xFFFFFF)
        return UIColor { @Sendable traits in traits.userInterfaceStyle == .dark ? dark : light }
    }

    /// The picker's dot, the web's `palette[accent][500]`.
    var swatch: Color {
        Color(uiColor: PaletteHue(rawValue: rawValue)?.shade(500) ?? primaryUIColor)
    }

    var label: LocalizedStringKey {
        let key = "settings.appearance.appTheme.color.values." + rawValue
        return LocalizedStringKey(key)
    }
}
