import SwiftUI
import ParchmentKit

/// Whether a button is the one action its screen exists for or one of the others (`docs/native/design/buttons.md`).
enum ActionProminence {
    case primary, secondary
    /// A primary in a semantic colour the caller tints it with, as guidance's green Go and red End.
    case signal
}

extension View {
    /// An action in a card's, sheet's or page's content. The primary is accent-filled glass; the rest are glass in the
    /// label colour, so the accent marks only the action that matters.
    @ViewBuilder
    func actionButton(_ prominence: ActionProminence = .secondary) -> some View {
        switch prominence {
        case .primary: buttonStyle(.glassProminent).modifier(OnAccent())
        case .signal: buttonStyle(.glassProminent)
        case .secondary: modifier(NeutralGlass())
        }
    }

    /// A selectable chip, such as a tab or a filter: filled in the label colour while selected, neutral glass otherwise.
    /// Never the accent, which marks the screen's one primary action.
    func chipButton(selected: Bool) -> some View {
        modifier(Chip(selected: selected))
            .buttonBorderShape(.capsule)
            .accessibilityAddTraits(selected ? .isSelected : [])
    }

    /// A round glass button in the label colour, over the map or a photo or in a card's header: map controls, a card's
    /// Close and Back, floating tools.
    func glassCircleButton(size: CGFloat = 44) -> some View { modifier(GlassCircle(size: size)) }

    /// A bare glyph that takes a whole `width` × `height` target, as a row's ⋯ or the Mac pane header's items; `filled`
    /// sits it in a grey circle, as Maps' Back and Close. Menus keep it too, where Catalyst's own styles shrink the target
    /// to the glyph.
    func glyphButton(width: CGFloat, height: CGFloat? = nil, filled: Bool = false) -> some View {
        menuStyle(.button).buttonStyle(GlyphButtonStyle(width: width, height: height ?? width, filled: filled))
    }
}

/// The accent's own text colour: white is too faint on the light accents dark mode uses.
private struct OnAccent: ViewModifier {
    @Environment(\.isEnabled) private var isEnabled

    func body(content: Content) -> some View {
        content.foregroundStyle(isEnabled ? AnyShapeStyle(Theme.primaryForeground) : AnyShapeStyle(.secondary))
    }
}

private struct GlyphButtonStyle: ButtonStyle {
    let width: CGFloat
    let height: CGFloat
    let filled: Bool
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .labelStyle(.iconOnly)
            .frame(width: width, height: height)
            .background(filled ? AnyShapeStyle(.fill.secondary) : AnyShapeStyle(.clear), in: .circle)
            .contentShape(filled ? AnyShape(.circle) : AnyShape(.rect))
            .opacity(!isEnabled ? 0.4 : configuration.isPressed ? 0.5 : 1)
            .hoverEffect(.highlight)
    }
}

/// A row's ⋯ menu.
struct MoreMenu<Items: View>: View {
    var width: CGFloat = 32
    var height: CGFloat?
    var label: LocalizedStringKey = "general.more"
    @ViewBuilder let items: Items

    var body: some View {
        Menu { items } label: { Image(systemName: "ellipsis") }
            .glyphButton(width: width, height: height)
            .foregroundStyle(.secondary)
            .accessibilityLabel(Text(label))
    }
}

/// Catalyst fills the glass button style with the tint, so the Mac draws neutral glass itself.
private struct NeutralGlass: ViewModifier {
    func body(content: Content) -> some View {
        if AppPlatform.isMac {
            content.buttonStyle(.bordered).tint(.primary)
        } else {
            content.buttonStyle(.glass).tint(.primary)
        }
    }
}

private struct Chip: ViewModifier {
    let selected: Bool

    func body(content: Content) -> some View {
        if !selected {
            content.modifier(NeutralGlass())
        } else if AppPlatform.isMac {
            content.buttonStyle(.borderedProminent).tint(.primary)
        } else {
            content.buttonStyle(.glassProminent).tint(.primary)
        }
    }
}

/// Draws the glass itself: the glass button style sizes its circle from the label and, on the Mac, fills it with the tint.
private struct GlassCircle: ViewModifier {
    let size: CGFloat
    @Environment(\.isEnabled) private var isEnabled

    func body(content: Content) -> some View {
        content
            .buttonStyle(.plain)
            .foregroundStyle(isEnabled ? .primary : .tertiary)
            .frame(width: size, height: size)
            .contentShape(.circle)
            .glassEffect(.regular.interactive(), in: .circle)
            .hoverEffect(.highlight)
    }
}

/// Close as a round glass button, where there's no bar to hold it: a card's header, a photo viewer, a floating tool.
struct CloseButton: View {
    static let size: CGFloat = 44
    var size: CGFloat = Self.size
    let action: () -> Void

    var body: some View {
        Button(role: .close, action: action) {
            Image(systemName: "xmark").scaledFont(17, weight: .medium, relativeTo: .body, cap: .xxxLarge)
        }
        .glassCircleButton(size: size)
    }
}

/// Clears a field or removes a chip's value.
struct ClearButton: View {
    let label: LocalizedStringKey
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "xmark.circle.fill").symbolRenderingMode(.hierarchical).foregroundStyle(.secondary)
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(Text(label))
    }
}
