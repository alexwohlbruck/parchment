import SwiftUI

/// One overlay row: a disclosure chevron, icon, name, the collapsed appearance, and a switch
/// (`LayerSelectorRow.vue`). A row with options expands to show them.
struct LayerSelectorRow: View {
    let node: SelectorNode
    let isExpanded: Bool
    let onToggleExpanded: () -> Void
    var previewPaths: [LayerAppearanceControls.PreviewPath] = []

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                label
                Toggle(node.name, isOn: Binding(get: { node.visible }, set: node.onToggle))
                    .labelsHidden()
            }

            if node.hasOptions {
                options
                    .padding(.leading, 24)
                    .padding(.top, 8)
                    .disclosureReveal(node.visible && isExpanded)
            }
        }
        .animation(.disclosure(reduceMotion: reduceMotion), value: isExpanded)
        .animation(.disclosure(reduceMotion: reduceMotion), value: node.visible)
    }

    private var label: some View {
        HStack(spacing: 10) {
            Image(systemName: "chevron.right")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .rotationEffect(.degrees(isExpanded ? 90 : 0))
                .frame(width: 14)
                .opacity(node.hasOptions ? 1 : 0)
                .accessibilityHidden(true)
            ItemIcon(node.icon ?? "Layers3", size: .xs, plain: true)
            Text(node.name)
                .lineLimit(dynamicTypeSize.isAccessibilitySize ? nil : 1)
            Spacer(minLength: 4)
            if node.hasOptions && node.visible && !isExpanded, let appearance = node.appearance {
                Text(LocalizedStringKey(appearance.name))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        }
        .frame(minHeight: 44)
        .contentShape(.rect)
        .onTapGesture { if node.hasOptions { onToggleExpanded() } }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(node.hasOptions ? .isButton : [])
        .accessibilityAction { if node.hasOptions { onToggleExpanded() } }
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
                HStack(spacing: 10) {
                    ItemIcon(child.icon ?? "Layers3", size: .xs, plain: true)
                    Text(child.name).lineLimit(dynamicTypeSize.isAccessibilitySize ? nil : 1)
                    Spacer(minLength: 4)
                    Toggle(child.name, isOn: Binding(get: { child.visible }, set: child.onToggle)).labelsHidden()
                }
                .frame(minHeight: 44)
            }
            if !node.filters.isEmpty {
                HStack(spacing: 6) {
                    ForEach(node.filters) { filter in
                        Toggle(filter.name, isOn: Binding(get: { filter.visible }, set: filter.onToggle))
                            .toggleStyle(.button)
                            .buttonBorderShape(.capsule)
                            .controlSize(.small)
                    }
                }
            }
        }
    }
}
