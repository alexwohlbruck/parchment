import ParchmentKit
import SwiftUI

/// The layer selector's Canvases tab (`buildCanvasesProjection`): a master switch that hides every canvas without
/// changing which are on, then one row per canvas, newest first, sharing its switch with the Library's.
struct CanvasesSelector: View {
    let canvases: [SavedCanvas]

    private let store = CanvasesStore.shared
    private let layers = LayersStore.shared

    var body: some View {
        let groupVisible = layers.groupOverrides[CanvasMapStore.groupId] ?? true
        let total = canvases.reduce(0) { $0 + Self.count($1) }
        Section {
            Toggle(isOn: Binding(get: { groupVisible }, set: { layers.setGroupOverride(CanvasMapStore.groupId, $0) })) {
                RowLabel(Text("layers.selector.showCanvases"),
                         subtitle: Text(t("layers.selector.canvasItemCount", ["count": String(total)], count: total)),
                         icon: RowIcon(lucide: "Shapes"))
            }
        }
        Section {
            ForEach(canvases) { canvas in
                Toggle(isOn: Binding(get: { store.activeIds.contains(canvas.id) }, set: { store.setActive(canvas.id, $0) })) {
                    HStack {
                        RowLabel(verbatim: CanvasEnvelope.title(canvas), icon: RowIcon { ItemIcon(look: CanvasEnvelope.icon(canvas), size: .sm) })
                        Spacer(minLength: 4)
                        if Self.count(canvas) > 0 { RowCount(count: Self.count(canvas)) }
                    }
                }
                .disabled(canvas.undecryptable || !groupVisible)
            }
        }
    }

    /// Layers plus marks, where the body is known.
    static func count(_ canvas: SavedCanvas) -> Int {
        (canvas.body["layers"]?.arrayValue?.count ?? 0) + (canvas.body["annotations"]?.arrayValue?.count ?? 0)
    }
}
