import Foundation
import Observation

/// `useLayerPreview`: the layer editor's draft as the map should draw it, and what the engine said when it couldn't.
@Observable
final class LayerPreviewStore {
    static let shared = LayerPreviewStore()

    struct Preview: Equatable {
        var source: [String: JSONValue]
        var layer: [String: JSONValue]
    }

    private(set) var preview: Preview?
    /// The engine's message for a draft it rejected; the last good preview stays.
    var error: String?

    /// A draft that fails validation draws nothing.
    func show(_ draft: LayerDraft?) {
        guard let draft, draft.issues.allSatisfy({ $0.message == "nameRequired" }) else {
            preview = nil
            return
        }
        var source = draft.sourceSpec
        source["id"] = nil
        var layer = draft.configuration
        layer["id"] = .string(LayerPreviewLayers.layerId)
        layer["source"] = .string(LayerPreviewLayers.sourceId)
        let next = Preview(source: source, layer: layer)
        guard next != preview else { return }
        preview = next
    }

    func clear() {
        preview = nil
        error = nil
    }
}
