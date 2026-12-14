import SwiftUI

extension View {
    /// A horizontal strip that scrolls out to its container's edges, its first item still on the content margin. It also
    /// runs under the side safe area, so on iPhone Duo's cover a strip reaches the screen edge instead of stopping short
    /// of the status column.
    func edgeToEdgeScroll(margin: CGFloat = 16) -> some View {
        contentMargins(.horizontal, margin, for: .scrollContent)
            .ignoresSafeArea(.container, edges: .horizontal)
    }
}
