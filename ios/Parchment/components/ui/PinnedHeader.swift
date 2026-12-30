import SwiftUI

extension View {
    /// A scroll view under a pinned title: the soft system edge at rest, as Maps' cards have it, and a hard edge only once
    /// rows have scrolled beneath the title, so they don't read through it.
    func pinnedHeader() -> some View { modifier(PinnedHeader()) }
}

private struct PinnedHeader: ViewModifier {
    @State private var scrolled = false

    func body(content: Content) -> some View {
        content
            .scrollEdgeEffectStyle(scrolled ? .hard : .soft, for: .top)
            .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 1 } action: { _, now in
                scrolled = now
            }
    }
}
