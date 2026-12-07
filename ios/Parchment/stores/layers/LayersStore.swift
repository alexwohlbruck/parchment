import Foundation
import Observation

/// The user's layers and their visibility, as the web's layers store merges them. Rows come only from the
/// default templates until the Library feature brings user-owned layers.
@Observable
final class LayersStore: AccountScoped {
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
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var server: URL?

    init(service: LayersService = .shared, scope: AccountScope = .shared, defaults: UserDefaults = .standard) {
        self.service = service
        self.scope = scope
        self.defaults = defaults
        layerOverrides = Self.load(Key.layerVisibility, defaults)
        groupOverrides = Self.load(Key.groupVisibility, defaults)
    }

    /// Paints the cached copy first, then refreshes it (`loadLayers`). Signed out there's no account, so
    /// no state, and the defaults hold only the imagery templates.
    func load(server: URL, account: AccountSession?) async {
        self.server = server
        if sources?.server != server {
            let cached = await service.cachedPublic(server: server)
            let state = if let account { await service.cachedState(account) ?? [] } else { [DefaultStateRow]() }
            guard self.server == server else { return }
            // The templates' tile URLs name their server, so another server's copy never paints.
            sources = cached.map {
                LayerSources(server: server, configuredIntegrations: $0.configuredIntegrations, templates: $0.templates, state: state)
            }
        }
        do {
            async let templates = service.fetchTemplates(server: server)
            let configured = try await service.fetchConfiguredIntegrations(server: server)
            let state = if let account { try await service.fetchState(account) } else { [DefaultStateRow]() }
            let fresh = LayerSources(server: server, configuredIntegrations: configured, templates: try await templates, state: state)
            guard self.server == server, account.map(scope.isCurrent) ?? true else { return }
            sources = fresh
        } catch {
            // The cached copy stays.
        }
    }

    /// `integration:updated` and reconnects: only the configured list changed.
    func refreshConfiguredIntegrations() async {
        guard let server, let configured = try? await service.fetchConfiguredIntegrations(server: server),
              self.server == server, sources?.server == server
        else { return }
        sources?.configuredIntegrations = configured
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

    /// For virtual groups the library doesn't hold, such as saved places.
    func setGroupOverride(_ id: String, _ visible: Bool) {
        groupOverrides[id] = visible
    }

    /// The bootstrap loads the account's layers; there's nothing to paint before it.
    func open(_ account: AccountSession) async {}

    /// The state belongs to the account; the signed-out defaults load once it has closed.
    func close() {
        server = nil
        sources = nil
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
