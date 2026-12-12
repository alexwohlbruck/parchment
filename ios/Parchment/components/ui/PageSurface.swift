import SwiftUI

extension EnvironmentValues {
    /// What a page's pinned columns and headers fill with to mask content scrolling beneath them: the page's own
    /// opaque background, or clear where the page sits on the Mac sidebar's glass.
    @Entry var pageSurface = AnyShapeStyle(Color(.systemBackground))
    /// The same for grouped pages.
    @Entry var groupedPageSurface = AnyShapeStyle(Color(.systemGroupedBackground))
    /// Whether the page itself is glass, as the Mac pane is, so cards and controls on it draw no opaque fill or glass.
    @Entry var isOnGlass = false
}

/// What a card or control draws on a glass page instead of its own fill.
enum GlassFallback {
    /// The translucent inset well.
    case well
    /// Nothing: the rows sit on the material, divided by their own hairlines.
    case none
}

extension View {
    /// A card's opaque `fill`, or `fallback` on a glass page.
    func cardBackground(_ fill: Color = Color(.secondarySystemGroupedBackground), in shape: some Shape,
                        onGlass fallback: GlassFallback = .well) -> some View {
        modifier(CardBackground(fill: fill, shape: shape, fallback: fallback))
    }

    /// Glass for a control on an opaque page, or the inset well on a page that is already glass.
    func controlGlass(_ glass: Glass = .regular, in shape: some Shape) -> some View {
        modifier(ControlGlass(glass: glass, shape: shape))
    }
}

private struct CardBackground<S: Shape>: ViewModifier {
    let fill: Color
    let shape: S
    let fallback: GlassFallback
    @Environment(\.isOnGlass) private var isOnGlass

    func body(content: Content) -> some View {
        switch (isOnGlass, fallback) {
        case (false, _): content.background(fill, in: shape)
        case (true, .well): content.background(Color(.tertiarySystemFill), in: shape)
        case (true, .none): content
        }
    }
}

private struct ControlGlass<S: Shape>: ViewModifier {
    let glass: Glass
    let shape: S
    @Environment(\.isOnGlass) private var isOnGlass

    func body(content: Content) -> some View {
        if isOnGlass {
            content.background(Color(.tertiarySystemFill), in: shape)
        } else {
            content.glassEffect(glass, in: shape)
        }
    }
}
