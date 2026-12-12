import Foundation
import Observation
import ParchmentKit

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
    /// The saved layer being edited, hidden from the map while its draft draws in its place.
    private(set) var hiddenLayerId: String?

    @ObservationIgnored private var fitted: Set<String> = []
    @ObservationIgnored private var fitting: Task<Void, Never>?
    @ObservationIgnored private var currentKey: String?
    @ObservationIgnored private let bounds: LayerBoundsService

    init(bounds: LayerBoundsService = .shared) {
        self.bounds = bounds
    }

    /// A draft that fails validation draws nothing. The first time a source's data draws, the map flies to it.
    func show(_ draft: LayerDraft?, hiding layerId: String? = nil) {
        hiddenLayerId = draft == nil ? nil : layerId
        guard let draft, draft.issues.allSatisfy({ $0.message == "nameRequired" }) else {
            preview = nil
            currentKey = nil
            return
        }
        fitToData(draft)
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
        hiddenLayerId = nil
        currentKey = nil
        fitting?.cancel()
        fitted = []
    }

    /// Once per distinct source, unless the draft moved on or the preview went off while fetching.
    private func fitToData(_ draft: LayerDraft) {
        let key = LayerBounds.sourceDataKey(draft.source)
        currentKey = key
        guard fitted.insert(key).inserted else { return }
        fitting?.cancel()
        let spec = draft.sourceSpec
        fitting = Task { [bounds] in
            guard let found = await bounds.bounds(spec), !Task.isCancelled, currentKey == key else { return }
            MapStore.shared.fit(found)
        }
    }
}
