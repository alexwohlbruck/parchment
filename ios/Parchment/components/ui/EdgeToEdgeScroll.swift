import SwiftUI

extension View {
    /// A horizontal strip that scrolls out to its container's edges under the side safe area, so on iPhone Duo it runs
    /// under the vertical bar to the screen edge. Its first and last items rest on the margin inside the safe area, so
    /// both can scroll fully clear of the bar.
    func edgeToEdgeScroll(margin: CGFloat = 16) -> some View {
        modifier(EdgeToEdgeScroll(margin: margin))
    }
}

private struct EdgeToEdgeScroll: ViewModifier {
    let margin: CGFloat
    @State private var insets = EdgeInsets()

    func body(content: Content) -> some View {
        content
            .contentMargins(.leading, margin + insets.leading, for: .scrollContent)
            .contentMargins(.trailing, margin + insets.trailing, for: .scrollContent)
            .ignoresSafeArea(.container, edges: .horizontal)
            .background {
                Color.clear.onGeometryChange(for: EdgeInsets.self, of: \.safeAreaInsets) { insets = $0 }
            }
    }
}
