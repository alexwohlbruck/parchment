import ParchmentKit
import SwiftUI

/// The layer selector's Collections tab (`LayerSelector.vue`, `buildSavedPlacesGroup`): a master switch for every
/// saved place, then a switch per collection, Frequents and Unfiled.
struct SavedPlacesSelector: View {
    let projection: SavedPlaces.Projection
    let placeCount: Int

    private let layers = LayersStore.shared

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                ItemIcon("Bookmark", color: .parchment, size: .xs, variant: .ghost)
                VStack(alignment: .leading, spacing: 0) {
                    Text("layers.selector.savedPlaces")
                    Text(t("layers.selector.placeCount", ["count": String(placeCount)], count: placeCount))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                Spacer(minLength: 4)
                Toggle(isOn: Binding(get: { projection.groupVisible }, set: { layers.setGroupOverride(SavedPlaces.groupId, $0) })) {
                    Text("layers.selector.savedPlaces")
                }
                .labelsHidden()
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)

            ForEach(projection.rows) { row in
                Divider().padding(.leading, 42)
                HStack(spacing: 10) {
                    ItemIcon(look: row.look, size: .xs)
                    Text(verbatim: row.name).lineLimit(1)
                    Spacer(minLength: 4)
                    if row.count > 0 {
                        Text(verbatim: "\(row.count)").font(.footnote).foregroundStyle(.secondary).monospacedDigit()
                    }
                    Toggle(isOn: Binding(get: { row.visible }, set: { layers.setOverrideVisibility(row.id, $0) })) {
                        Text(verbatim: row.name)
                    }
                    .labelsHidden()
                    .disabled(row.locked || !projection.groupVisible)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .opacity(projection.groupVisible ? 1 : 0.5)
            }
        }
        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 16, style: .continuous))
    }
}
