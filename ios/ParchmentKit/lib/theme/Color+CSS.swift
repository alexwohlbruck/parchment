import SwiftUI

extension Color {
    /// A CSS colour from the data (a line's or a mode's), or `fallback` when it doesn't parse.
    public init(css: String?, fallback: Color = .gray) {
        if let css, let parsed = CSSColor(css.hasPrefix("#") || css.contains("(") ? css : "#\(css)") {
            self.init(uiColor: UIColor(css: parsed))
        } else {
            self = fallback
        }
    }
}
