import SwiftUI

struct MapControlButton: View {
    let label: String
    let systemImage: String
    /// A toggle's state: on, it's tinted and read as selected.
    var isOn: Bool?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 17, weight: .medium))
                .modifier(ToggleTint(isOn: isOn))
                .contentTransition(.symbolEffect(.replace))
                .frame(width: 28, height: 28)
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .controlSize(.large)
        .accessibilityLabel(label)
        .accessibilityAddTraits(isOn == true ? .isSelected : [])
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
