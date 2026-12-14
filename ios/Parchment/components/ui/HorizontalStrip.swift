import SwiftUI

extension View {
    /// A horizontal scroll strip (`docs/native/design/strips.md`): it bleeds to its container's edges and under the side
    /// safe area, so on iPhone Duo it runs under the vertical bar. Its first item rests on the content margin, and its
    /// last can scroll fully clear of the bar. The partly visible last item is the only cue that there's more: no
    /// fades, masks or blurs.
    func horizontalStrip(margin: CGFloat = 16) -> some View {
        modifier(HorizontalStrip(margin: margin))
    }
}

private struct HorizontalStrip: ViewModifier {
    let margin: CGFloat
    @State private var insets = EdgeInsets()

    func body(content: Content) -> some View {
        content
            .scrollIndicators(.never)
            .scrollClipDisabled()
            .contentMargins(.leading, margin + insets.leading, for: .scrollContent)
            .contentMargins(.trailing, margin + insets.trailing, for: .scrollContent)
            .ignoresSafeArea(.container, edges: .horizontal)
            .background {
                Color.clear.onGeometryChange(for: EdgeInsets.self, of: \.safeAreaInsets) { insets = $0 }
            }
    }
}
