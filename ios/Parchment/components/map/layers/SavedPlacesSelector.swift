import ParchmentKit
import SwiftUI

/// The layer selector's Collections tab (`LayerSelector.vue`, `buildSavedPlacesGroup`): a master switch for every
/// saved place, then a switch per collection, Frequents and Unfiled.
struct SavedPlacesSelector: View {
    let projection: SavedPlaces.Projection
    let placeCount: Int

    private let layers = LayersStore.shared

    var body: some View {
        Section {
            Toggle(isOn: Binding(get: { projection.groupVisible }, set: { layers.setGroupOverride(SavedPlaces.groupId, $0) })) {
                RowLabel("layers.selector.savedPlaces",
                         subtitle: Text(t("layers.selector.placeCount", ["count": String(placeCount)], count: placeCount)),
                         systemImage: "bookmark")
            }
        }
        Section {
            ForEach(projection.rows) { row in
                Toggle(isOn: Binding(get: { row.visible }, set: { layers.setOverrideVisibility(row.id, $0) })) {
                    HStack {
                        RowLabel(verbatim: row.name, icon: RowIcon { ItemIcon(look: row.look, size: .sm) })
                        Spacer(minLength: 4)
                        if row.count > 0 { RowCount(count: row.count) }
                    }
                }
                .disabled(row.locked || !projection.groupVisible)
            }
        }
    }
}
