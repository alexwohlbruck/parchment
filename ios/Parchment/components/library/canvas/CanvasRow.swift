import ParchmentKit
import SwiftUI

/// `CanvasCard.vue` as a compact row: its icon, the name with a lock when private, the layer count with the
/// description, and Show on the map.
struct CanvasRow: View {
    let canvas: SavedCanvas
    let actions: CanvasActions
    var open: (() -> Void)?

    var body: some View {
        OpenableRow(open: open) {
            HStack(spacing: 12) {
                ItemIcon(look: CanvasEnvelope.icon(canvas), size: .md)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 4) {
                        Text(verbatim: CanvasEnvelope.title(canvas))
                            .font(.body.weight(.medium))
                            .lineLimit(1)
                        if canvas.isPrivate && !canvas.undecryptable {
                            Image(systemName: "lock.fill")
                                .scaledFont(12, relativeTo: .caption)
                                .foregroundStyle(.secondary)
                                .accessibilityLabel(Text("library.privacy.schemes.user-e2ee.title"))
                        }
                    }
                    Text(verbatim: subtitle)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
        } trailing: {
            Toggle("canvases.showOnMap", isOn: Binding(get: { CanvasesStore.shared.activeIds.contains(canvas.id) },
                                                        set: { CanvasesStore.shared.setActive(canvas.id, $0) }))
                .labelsHidden()
                .disabled(canvas.undecryptable)
            MoreMenu { CanvasMenuItems(canvas: canvas, actions: actions) }
        }
        .contextMenu { CanvasMenuItems(canvas: canvas, actions: actions) }
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            Button("general.delete", systemImage: "trash", role: .destructive) { actions.confirmDelete(canvas) }
            Button(canvas.isArchived ? "general.unarchive" : "general.archive",
                   systemImage: canvas.isArchived ? "tray.and.arrow.up" : "archivebox") {
                actions.setArchived(canvas, !canvas.isArchived)
            }
            .tint(.indigo)
        }
    }

    private var subtitle: String {
        if canvas.undecryptable { return String(localized: "library.privacy.needsIdentity") }
        let layers = CanvasEnvelope.layerCount(canvas)
        let count = t("canvases.layerCount", ["count": layers], count: layers)
        return [count, canvas.metadata.description?.nilIfEmpty].compactMap { $0 }.joined(separator: " · ")
    }
}
