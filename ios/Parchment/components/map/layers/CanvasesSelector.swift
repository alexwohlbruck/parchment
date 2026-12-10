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
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                ItemIcon("Shapes", color: .parchment, size: .xs, variant: .ghost)
                VStack(alignment: .leading, spacing: 0) {
                    Text("layers.selector.showCanvases")
                    Text(t("layers.selector.canvasItemCount", ["count": String(total)], count: total))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                Spacer(minLength: 4)
                Toggle(isOn: Binding(get: { groupVisible }, set: { layers.setGroupOverride(CanvasMapStore.groupId, $0) })) {
                    Text("layers.selector.showCanvases")
                }
                .labelsHidden()
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)

            ForEach(canvases) { canvas in
                Divider().padding(.leading, 42)
                HStack(spacing: 10) {
                    ItemIcon(look: CanvasEnvelope.icon(canvas), size: .xs)
                    Text(verbatim: CanvasEnvelope.title(canvas)).lineLimit(1)
                    Spacer(minLength: 4)
                    if Self.count(canvas) > 0 {
                        Text(verbatim: "\(Self.count(canvas))").font(.footnote).foregroundStyle(.secondary).monospacedDigit()
                    }
                    Toggle(isOn: Binding(get: { store.activeIds.contains(canvas.id) }, set: { store.setActive(canvas.id, $0) })) {
                        Text(verbatim: CanvasEnvelope.title(canvas))
                    }
                    .labelsHidden()
                    .disabled(canvas.undecryptable || !groupVisible)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .opacity(groupVisible ? 1 : 0.5)
            }
        }
        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 16, style: .continuous))
    }

    /// Layers plus marks, where the body is known.
    static func count(_ canvas: SavedCanvas) -> Int {
        (canvas.body["layers"]?.arrayValue?.count ?? 0) + (canvas.body["annotations"]?.arrayValue?.count ?? 0)
    }
}
