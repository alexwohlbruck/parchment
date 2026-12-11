import ParchmentKit
import SwiftUI

extension Color {
    /// A CSS colour string from the shared palettes and exports; nil when it doesn't parse.
    init?(css: String) {
        guard let parsed = CSSColor(css) else { return nil }
        self.init(uiColor: UIColor(css: parsed))
    }
}
