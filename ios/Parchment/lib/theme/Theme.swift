import SwiftUI

/// Brand tokens from the web's `.theme-parchment`. Surfaces come from system materials instead.
enum Theme {
    static let primaryUIColor = UIColor { traits in
        traits.userInterfaceStyle == .dark
            ? UIColor(hue: 36, saturation: 50, lightness: 55)
            : UIColor(hue: 36, saturation: 45, lightness: 37)
    }

    static let primary = Color(uiColor: primaryUIColor)
}
