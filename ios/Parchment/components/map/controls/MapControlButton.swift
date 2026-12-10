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
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .controlSize(.large)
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
