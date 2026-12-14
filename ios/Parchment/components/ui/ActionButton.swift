import SwiftUI
import ParchmentKit

/// Whether a button is the one action its screen exists for or one of the others (`docs/native/design/buttons.md`).
enum ActionProminence {
    case primary, secondary
}

extension View {
    /// An action in a card's, sheet's or page's content. The primary is accent-filled glass; the rest are glass in the
    /// label colour, so the accent marks only the action that matters.
    @ViewBuilder
    func actionButton(_ prominence: ActionProminence = .secondary) -> some View {
        switch prominence {
        case .primary: buttonStyle(.glassProminent)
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
