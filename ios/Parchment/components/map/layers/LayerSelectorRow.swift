import SwiftUI

/// One overlay row: icon, name and switch, with the chosen appearance underneath (`LayerSelectorRow.vue`). A row with
/// options opens from its name to show them.
struct LayerSelectorRow: View {
    let node: SelectorNode
    let isExpanded: Bool
    let onToggleExpanded: () -> Void
    var previewPaths: [LayerAppearanceControls.PreviewPath] = []

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Toggle(isOn: Binding(get: { node.visible }, set: node.onToggle)) { label }
            if node.hasOptions {
                options
                    .padding(.vertical, 8)
                    .disclosureReveal(node.visible && isExpanded)
            }
        }
        .animation(.disclosure(reduceMotion: reduceMotion), value: isExpanded)
        .animation(.disclosure(reduceMotion: reduceMotion), value: node.visible)
    }

    private var label: some View {
        RowLabel(icon: RowIcon(lucide: node.icon ?? "Layers3"), subtitle: appearance) {
            HStack(spacing: 6) {
                Text(node.name)
                if node.hasOptions {
                    Image(systemName: "chevron.down")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .rotationEffect(.degrees(isExpanded ? 180 : 0))
                        .accessibilityHidden(true)
                }
            }
        }
        .contentShape(.rect)
        .onTapGesture { if node.hasOptions { onToggleExpanded() } }
        .accessibilityAction(named: Text(isExpanded ? "general.collapse" : "general.expand")) {
            if node.hasOptions { onToggleExpanded() }
        }
    }

    /// The appearance it draws, while its options are closed.
    private var appearance: Text? {
        guard node.hasOptions, node.visible, !isExpanded, let appearance = node.appearance else { return nil }
        return Text(LocalizedStringKey(appearance.name))
    }

    private var options: some View {
        VStack(alignment: .leading, spacing: 10) {
            if node.appearances.count > 1, let appearance = node.appearance {
                LayerAppearancePicker(
                    appearances: node.appearances,
                    selected: appearance.id,
                    paths: previewPaths,
                    onSelect: node.onAppearance
                )
            }
            ForEach(node.children) { child in
                Toggle(isOn: Binding(get: { child.visible }, set: child.onToggle)) {
                    RowLabel(verbatim: child.name, icon: RowIcon(lucide: child.icon ?? "Layers3"))
                }
                .frame(minHeight: 44)
            }
            if !node.filters.isEmpty {
                HStack(spacing: 6) {
                    ForEach(node.filters) { filter in
                        Button(filter.name) { filter.onToggle(!filter.visible) }
                            .chipButton(selected: filter.visible)
                            .controlSize(.small)
                    }
                }
            }
        }
    }
}
