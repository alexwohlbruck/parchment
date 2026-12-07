import Foundation

/// Everything the layer list is built from, for one server.
nonisolated struct LayerSources: Codable, Equatable, Sendable {
    var server: URL
    /// The `integrationId`s configured on the server.
    var configuredIntegrations: [String]
    var templates: DefaultTemplates
    var state: [DefaultStateRow]
}

/// Fetches the default layer templates, the configured integrations and the user's state for them. The
/// first two are public, so they're cached per server on the device; the state belongs to the account.
final class LayersService {
    static let shared = LayersService()

    enum Key {
        static let templates = "layers:defaults"
        static let configuredIntegrations = "integrations:configured"
        static let defaultState = "layers:default-state"
    }

    private let api: ApiClient
    private let documents: ServerDocumentCache

    init(api: ApiClient = .shared, documents: ServerDocumentCache = .shared) {
        self.api = api
        self.documents = documents
    }

    /// Refetched at every launch, so these never go stale by age.
    func cachedPublic(server: URL) async -> (configuredIntegrations: [String], templates: DefaultTemplates)? {
        guard let templates = await documents.read(DefaultTemplates.self, server: server, key: Key.templates, maxAge: nil),
              let configured = await documents.read([String].self, server: server, key: Key.configuredIntegrations, maxAge: nil)
        else { return nil }
        return (configured.value, templates.value)
    }

    func cachedState(_ account: AccountSession) async -> [DefaultStateRow]? {
        try? await account.database.document(Key.defaultState, as: [DefaultStateRow].self)
    }

    func fetchConfiguredIntegrations(server: URL) async throws -> [String] {
        let integrations: [ConfiguredIntegration] = try await api.get("integrations/configured", server: server)
        let ids = integrations.map(\.integrationId)
        await documents.write(ids, server: server, key: Key.configuredIntegrations)
        return ids
    }

    func fetchTemplates(server: URL) async throws -> DefaultTemplates {
        let templates: DefaultTemplates = try await api.get("library/layers/defaults", server: server)
        await documents.write(templates, server: server, key: Key.templates)
        return templates
    }

    func fetchState(_ account: AccountSession) async throws -> [DefaultStateRow] {
        let state: [DefaultStateRow] = try await api.get("library/layers/default-state", server: account.server)
        try? await account.database.setDocument(Key.defaultState, state)
        return state
    }
}
