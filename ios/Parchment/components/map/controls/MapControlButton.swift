import SwiftUI
import ParchmentKit

struct MapControlButton: View {
    let label: String
    let systemImage: String
    /// What Voice Control also answers to, after the label.
    var inputLabels: [String] = []
    /// A toggle's state: on, it's tinted and read as selected.
    var isOn: Bool?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .scaledFont(17, weight: .medium, relativeTo: .body, cap: .xxxLarge)
                .modifier(ToggleTint(isOn: isOn))
                .contentTransition(.symbolEffect(.replace))
                .frame(minWidth: 28, minHeight: 28)
        }
        .modifier(ControlGlass())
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
    func body(content: Content) -> some View {
        if AppPlatform.isMac {
            content
                .buttonStyle(.plain)
                .frame(width: 44, height: 44)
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
