import Foundation
import Observation

/// The user's layers and their visibility, as the web's layers store merges them. Rows come only from the
/// default templates until the Library feature brings user-owned layers.
@Observable
final class LayersStore {
    static let shared = LayersStore()

    private enum Key {
        static let layerVisibility = "parchment-layer-visibility"
        static let groupVisibility = "parchment-group-visibility"
    }

    private(set) var sources: LayerSources? { didSet { rebuild() } }
    private(set) var library = LayerLibrary.empty

    /// Device-only visibility, keyed by template id. Never sent to the server.
    private(set) var layerOverrides: [String: Bool] {
        didSet { save(layerOverrides, Key.layerVisibility); rebuild() }
    }
    private(set) var groupOverrides: [String: Bool] {
        didSet { save(groupOverrides, Key.groupVisibility); rebuild() }
    }

    @ObservationIgnored private let service: LayersService
    @ObservationIgnored private let defaults: UserDefaults

    init(service: LayersService = .shared, defaults: UserDefaults = .standard) {
        self.service = service
        self.defaults = defaults
        layerOverrides = Self.load(Key.layerVisibility, defaults)
        groupOverrides = Self.load(Key.groupVisibility, defaults)
    }

    /// Serves the cached copy first, then refreshes it (`loadLayers`).
    func load(server: URL, signedIn: Bool) async {
        if sources?.server != server { sources = service.cached(server: server) }
        if let fresh = try? await service.fetch(server: server, signedIn: signedIn) { sources = fresh }
    }

    /// Signing out drops the account's copy; the public defaults then bring back the imagery.
    func signOut(server: URL) async {
        service.clearCache()
        sources = nil
        await load(server: server, signedIn: false)
    }

    func isVisible(groupId: String) -> Bool {
        library.group(groupId)?.visible ?? false
    }

    /// Switches a group with every group and layer inside it, as the web's cascade does.
    func setGroupVisible(_ groupId: String, _ visible: Bool) {
        let cascade = library.groupCascade(groupId)
        var groups = groupOverrides
        for id in cascade.groups { groups[id] = visible }
        var layers = layerOverrides
        for id in cascade.layers { layers[id] = visible }
        groupOverrides = groups
        layerOverrides = layers
    }

    /// For rows that aren't layers, such as the transit filters, stored in the same map.
    func overrideVisibility(_ id: String) -> Bool? { layerOverrides[id] }

    func setOverrideVisibility(_ id: String, _ visible: Bool) {
        layerOverrides[id] = visible
    }

    private func rebuild() {
        guard let sources else { return library = .empty }
        library = LayerLibrary(
            templates: sources.templates,
            state: sources.state,
            configuredIntegrations: sources.configuredIntegrations,
            layerOverrides: layerOverrides,
            groupOverrides: groupOverrides
        )
    }

    private func save(_ map: [String: Bool], _ key: String) {
        defaults.set(try? String(decoding: JSONEncoder().encode(map), as: UTF8.self), forKey: key)
    }

    private static func load(_ key: String, _ defaults: UserDefaults) -> [String: Bool] {
        defaults.string(forKey: key).flatMap { try? JSONDecoder().decode([String: Bool].self, from: Data($0.utf8)) } ?? [:]
    }
}
