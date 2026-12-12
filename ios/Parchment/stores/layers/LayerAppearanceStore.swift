import Foundation
import Observation
import ParchmentKit

/// Which appearance each built-in layer shows, kept across launches, and the child groups that follow from it.
@Observable
final class LayerAppearanceStore {
    static let shared = LayerAppearanceStore()

    private static let key = "layer-appearances"

    private(set) var chosen: [String: String] {
        didSet { defaults.set(try? String(decoding: JSONEncoder().encode(chosen), as: UTF8.self), forKey: Self.key) }
    }
    /// From the style export's `controls.json`.
    var table: LayerAppearanceTable

    @ObservationIgnored private let layers: LayersStore
    @ObservationIgnored private let defaults: UserDefaults

    init(layers: LayersStore = .shared, table: LayerAppearanceTable? = nil, defaults: UserDefaults = .standard) {
        self.layers = layers
        self.defaults = defaults
        self.table = table ?? BasemapStyleService.shared.layerAppearances()
        chosen = defaults.string(forKey: Self.key)
            .flatMap { try? JSONDecoder().decode([String: String].self, from: Data($0.utf8)) } ?? [:]
    }

    func appearances(of layerId: String) -> [LayerAppearance] {
        table[layerId] ?? []
    }

    func appearance(of layerId: String) -> LayerAppearance? {
        LayerAppearances.resolve(layerId, stored: chosen[layerId], in: table)
    }

    func setAppearance(_ appearanceId: String, of layerId: String) {
        chosen[layerId] = appearanceId
        apply(layerId)
    }

    /// The layer's switch, then its child groups brought in line with its appearance.
    func setLayerVisible(_ layerId: String, _ visible: Bool) {
        layers.setGroupVisible(layerId, visible)
        apply(layerId)
    }

    /// Another device's choices, each kept only when this app has that appearance, then every layer brought in line.
    func adopt(_ remote: [String: JSONValue]) {
        let known = remote.compactMapValues(\.stringValue).filter { group, id in table[group]?.contains { $0.id == id } ?? false }
        guard !known.isEmpty else { return }
        chosen.merge(known) { _, new in new }
        for layerId in chosen.keys.sorted() { apply(layerId) }
    }

    private func apply(_ layerId: String) {
        guard let layer = layers.library.group(layerId), let appearance = appearance(of: layerId) else { return }
        let wanted = LayerAppearances.groupVisibility(layerId, layerVisible: layer.visible, appearance: appearance, in: table)
        for (groupId, visible) in wanted.sorted(by: { $0.key < $1.key }) {
            if let group = layers.library.group(groupId), group.visible != visible {
                layers.setGroupVisible(groupId, visible)
            }
        }
    }
}
