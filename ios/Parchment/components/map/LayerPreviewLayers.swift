@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The layer editor's draft on the map (`useLayerPreview`), under the preview ids, below the `route` slot. A draft the
/// engine rejects leaves the last good one and says why.
@MainActor
final class LayerPreviewLayers {
    nonisolated static let layerId = "layer-editor-preview"
    nonisolated static let sourceId = "layer-editor-preview-source"

    private let store: LayerPreviewStore
    private weak var style: MLNStyle?
    private var anchor: String?
    private var drawn: LayerPreviewStore.Preview?

    init(store: LayerPreviewStore = .shared) {
        self.store = store
        observe()
    }

    func attach(to style: MLNStyle, styleJSON: String?) {
        self.style = style
        anchor = SelectedPlaceLayers.slotAnchors(styleJSON)["route"]
        drawn = nil
        sync()
    }

    private func observe() {
        withObservationTracking { sync() } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
    }

    private func sync() {
        let next = store.preview
        guard let style, next != drawn else { return }
        let previous = drawn
        remove(from: style)
        drawn = nil
        guard let next else { return }
        do {
            try add(next, to: style)
            drawn = next
            store.error = nil
        } catch {
            remove(from: style)
            store.error = error.localizedDescription
            if let previous, (try? add(previous, to: style)) != nil { drawn = previous }
        }
    }

    private func add(_ preview: LayerPreviewStore.Preview, to style: MLNStyle) throws {
        try style.addSource(identifier: Self.sourceId, json: JSONText.string(.object(preview.source)))
        let below = anchor.flatMap { style.layer(withIdentifier: $0) != nil ? $0 : nil }
        _ = try style.addLayer(json: JSONText.string(.object(preview.layer)), below: below)
    }

    private func remove(from style: MLNStyle) {
        if let layer = style.layer(withIdentifier: Self.layerId) { style.removeLayer(layer) }
        if let source = style.source(withIdentifier: Self.sourceId) { style.removeSource(source) }
    }
}
