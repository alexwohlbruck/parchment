import Foundation
import Observation
import ParchmentKit

/// The user's layers and their visibility, as the web's layers store merges them: the default templates with the
/// user's sidecar state, and the layers and groups the user owns.
@Observable
final class LayersStore: AccountScoped {
    static let shared = LayersStore()

    private enum Key {
        static let layerVisibility = "parchment-layer-visibility"
        static let groupVisibility = "parchment-group-visibility"
    }

    private(set) var sources: LayerSources? { didSet { rebuild() } }
    /// Each configured integration's public fields, from the last answer this session.
    private var integrationConfigs: [String: [String: JSONValue]] = [:]
    private(set) var library = LayerLibrary.empty
    private(set) var userLayers: [UserLayer] = [] { didSet { rebuild() } }
    private(set) var userGroups: [UserLayerGroup] = [] { didSet { rebuild() } }
    private(set) var isLoading = false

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
    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var repository: UserLayerRepository?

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
        isLoading = sources == nil
        defer { if self.server == server { isLoading = false } }
        do {
            async let templates = service.fetchTemplates(server: server)
            let configured = try await service.fetchConfiguredIntegrations(server: server)
            let state = if let account { try await service.fetchState(account) } else { [DefaultStateRow]() }
            let fresh = LayerSources(server: server, configuredIntegrations: configured.map(\.integrationId), templates: try await templates, state: state)
            guard self.server == server, account.map(scope.isCurrent) ?? true else { return }
            sources = fresh
            integrationConfigs = Self.configs(configured)
            IntegrationsStore.shared.update(configured)
        } catch {
            // The cached copy stays.
            IntegrationsStore.shared.settle()
        }
        if let account { await refreshOwned(account) }
    }

    /// The user's own layers and groups; a failure keeps what's painted.
    private func refreshOwned(_ account: AccountSession) async {
        guard let (layers, groups) = try? await (service.fetchUserLayers(server: account.server), service.fetchUserGroups(server: account.server)),
              scope.isCurrent(account)
        else { return }
        setUserLayers(layers)
        setUserGroups(groups)
    }

    /// After a write fails: the server's copy wins again.
    func reload() async {
        guard let account else { return }
        await load(server: account.server, account: account)
    }

    var accountServer: URL? { account?.server }
    var templates: DefaultTemplates { sources?.templates ?? DefaultTemplates(layers: [], groups: []) }
    var state: [DefaultStateRow] { sources?.state ?? [] }
    var isIntegrationAvailable: (String?) -> Bool { LayerLibrary.integrationFilter(sources?.configuredIntegrations ?? []) }

    func stateRow(_ templateId: String, _ type: DefaultStateRow.Kind) -> DefaultStateRow? {
        state.first { $0.templateId == templateId && $0.type == type }
    }

    func setUserLayers(_ layers: [UserLayer]) {
        userLayers = layers
        guard let repository else { return }
        Task { try? await repository.replaceLayers(layers) }
    }

    func setUserGroups(_ groups: [UserLayerGroup]) {
        userGroups = groups
        guard let repository else { return }
        Task { try? await repository.replaceGroups(groups) }
    }

    /// Applies a sidecar patch locally as the server will (`upsertLocalState`), and keeps it for the next launch.
    func upsertState(_ templateId: String, _ type: DefaultStateRow.Kind, _ patch: [String: JSONValue]) {
        guard var sources else { return }
        var row = sources.state.first { $0.templateId == templateId && $0.type == type } ?? DefaultStateRow(templateId: templateId, type: type)
        DefaultLayerState.apply(patch, to: &row)
        if let index = sources.state.firstIndex(where: { $0.templateId == templateId && $0.type == type }) {
            sources.state[index] = row
        } else {
            sources.state.append(row)
        }
        self.sources = sources
        if let account { Task { [state = sources.state] in try? await account.database.setDocument(LayersService.Key.defaultState, state) } }
    }

    /// `integration:updated` and reconnects: only the configured list changed.
    func refreshConfiguredIntegrations() async {
        guard let server, let configured = try? await service.fetchConfiguredIntegrations(server: server),
              self.server == server, sources?.server == server
        else { return }
        sources?.configuredIntegrations = configured.map(\.integrationId)
        integrationConfigs = Self.configs(configured)
        IntegrationsStore.shared.update(configured)
    }

    /// `getIntegrationConfigValue`: a configured integration's public field, as text.
    func integrationConfigValue(_ integrationId: String, _ key: String) -> String? {
        integrationConfigs[integrationId]?[key]?.stringValue?.nilIfEmpty
    }

    private static func configs(_ integrations: [ConfiguredIntegration]) -> [String: [String: JSONValue]] {
        Dictionary(integrations.compactMap { i in i.config.map { (i.integrationId, $0) } }, uniquingKeysWith: { first, _ in first })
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

    /// Paints the user's own layers from the account's database; the bootstrap loads the rest.
    func open(_ account: AccountSession) async {
        self.account = account
        let repository = UserLayerRepository(account: account)
        self.repository = repository
        guard let (layers, groups) = try? await repository.load(), self.account === account else { return }
        userLayers = layers
        userGroups = groups
    }

    /// The state belongs to the account; the signed-out defaults load once it has closed.
    func close() {
        server = nil
        sources = nil
        account = nil
        repository = nil
        userLayers = []
        userGroups = []
    }

    private func rebuild() {
        guard let sources else { return library = .empty }
        library = LayerLibrary(
            templates: sources.templates,
            state: sources.state,
            configuredIntegrations: sources.configuredIntegrations,
            layerOverrides: layerOverrides,
            groupOverrides: groupOverrides,
            userLayers: userLayers,
            userGroups: userGroups
        )
    }

    private func save(_ map: [String: Bool], _ key: String) {
        defaults.set(try? String(decoding: JSONEncoder().encode(map), as: UTF8.self), forKey: key)
    }

    private static func load(_ key: String, _ defaults: UserDefaults) -> [String: Bool] {
        defaults.string(forKey: key).flatMap { try? JSONDecoder().decode([String: Bool].self, from: Data($0.utf8)) } ?? [:]
    }
}
