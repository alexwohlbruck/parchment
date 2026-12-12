import SwiftUI
import ParchmentKit

struct MapControlButton: View {
    let label: String
    let systemImage: String
    /// What Voice Control also answers to, after the label.
    var inputLabels: [String] = []
    /// A toggle's state: on, it's tinted and read as selected.
    var isOn: Bool?
    /// Inside a `MapControlGroup`, which draws the glass around its buttons.
    var grouped = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .scaledFont(MapControlMetrics.glyph, weight: .medium, relativeTo: .body, cap: .xxxLarge)
                .modifier(ToggleTint(isOn: isOn))
                .contentTransition(.symbolEffect(.replace))
                .frame(minWidth: 28, minHeight: 28)
        }
        .modifier(ControlGlass(grouped: grouped))
        .help(Text(verbatim: label))
        .accessibilityLabel(label)
        .accessibilityInputLabels([label] + inputLabels)
        .accessibilityAddTraits(isOn == true ? .isSelected : [])
        .accessibilityShowsLargeContentViewer {
            Image(systemName: systemImage)
            Text(verbatim: label)
        }
    }
}

/// On the Mac the glass button style fills with the app's tint, so the control draws neutral glass itself, as the zoom
/// capsule does and as Maps' controls are.
private struct ControlGlass: ViewModifier {
    var grouped: Bool

    func body(content: Content) -> some View {
        if grouped {
            content
                .buttonStyle(.plain)
                .frame(width: MapControlMetrics.size, height: MapControlMetrics.size)
                .contentShape(.rect)
                .hoverEffect(.highlight)
        } else if AppPlatform.isMac {
            content
                .buttonStyle(.plain)
                .frame(width: MapControlMetrics.size, height: MapControlMetrics.size)
                .contentShape(.circle)
                .glassEffect(.regular.interactive(), in: .circle)
        } else {
            content.buttonStyle(.glass).buttonBorderShape(.circle).controlSize(.large)
        }
    }
}

private struct ToggleTint: ViewModifier {
    var isOn: Bool?

    func body(content: Content) -> some View {
        if let isOn {
            content.foregroundStyle(isOn ? Theme.primary : Color.primary).symbolEffect(.bounce, value: isOn)
        } else {
            content
        }
    }
}

enum MapControlMetrics {
    /// Maps on Mac draws its map controls at 36 pt; touch keeps 44.
    static var size: CGFloat { AppPlatform.isMac ? 36 : 44 }
    static var glyph: CGFloat { AppPlatform.isMac ? 15 : 17 }
}

/// Map controls sharing one glass capsule, as Maps stacks map modes over location.
struct MapControlGroup<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(spacing: 0) { content }
            .glassEffect(.regular.interactive(), in: .capsule)
    }
}
