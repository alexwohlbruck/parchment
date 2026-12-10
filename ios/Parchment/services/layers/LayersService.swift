import Foundation
import ParchmentKit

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

    func fetchConfiguredIntegrations(server: URL) async throws -> [ConfiguredIntegration] {
        let integrations: [ConfiguredIntegration] = try await api.get("integrations/configured", server: server)
        await documents.write(integrations.map(\.integrationId), server: server, key: Key.configuredIntegrations)
        return integrations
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

    // MARK: the user's own layers (`layer-crud.service.ts`)

    func fetchUserLayers(server: URL) async throws -> [UserLayer] {
        let rows: [JSONValue] = try await api.get("library/layers", server: server)
        return rows.compactMap(UserLayer.init)
    }

    func fetchUserGroups(server: URL) async throws -> [UserLayerGroup] {
        let rows: [JSONValue] = try await api.get("library/layers/groups", server: server)
        return rows.compactMap(UserLayerGroup.init)
    }

    func createLayer(_ fields: [String: JSONValue], server: URL) async throws -> UserLayer {
        let json: JSONValue = try await api.post("library/layers", body: JSONValue.object(fields), server: server)
        guard let layer = UserLayer(json: json) else { throw ApiError.emptyResponse }
        return layer
    }

    func updateLayer(_ id: String, _ fields: [String: JSONValue], server: URL) async throws -> UserLayer {
        let json: JSONValue = try await api.put("library/layers/\(id)", body: JSONValue.object(fields), server: server)
        guard let layer = UserLayer(json: json) else { throw ApiError.emptyResponse }
        return layer
    }

    func deleteLayer(_ id: String, server: URL) async throws {
        try await api.delete("library/layers/\(id)", server: server)
    }

    func createGroup(_ fields: [String: JSONValue], server: URL) async throws -> UserLayerGroup {
        let json: JSONValue = try await api.post("library/layers/groups", body: JSONValue.object(fields), server: server)
        guard let group = UserLayerGroup(json: json) else { throw ApiError.emptyResponse }
        return group
    }

    func updateGroup(_ id: String, _ fields: [String: JSONValue], server: URL) async throws -> UserLayerGroup {
        let json: JSONValue = try await api.put("library/layers/groups/\(id)", body: JSONValue.object(fields), server: server)
        guard let group = UserLayerGroup(json: json) else { throw ApiError.emptyResponse }
        return group
    }

    func deleteGroup(_ id: String, server: URL) async throws {
        try await api.delete("library/layers/groups/\(id)", server: server)
    }

    /// A template's sidecar row: only the fields given change.
    func patchDefaultState(_ templateId: String, type: DefaultStateRow.Kind, _ patch: [String: JSONValue], server: URL) async throws {
        var body = patch
        body["templateId"] = .string(templateId)
        body["type"] = .string(type.rawValue)
        _ = try await api.put("library/layers/default-state", body: JSONValue.object(body), server: server)
    }

    func reorder(_ updates: [LayerReorder.OwnedUpdate], server: URL) async throws {
        _ = try await api.put("library/layers/reorder", body: JSONValue.object(["items": .array(updates.map(\.json))]), server: server)
    }

    func moveLayer(_ id: String, to groupId: String?, order: Int, server: URL) async throws {
        _ = try await api.put("library/layers/\(id)/move", body: JSONValue.object([
            "targetGroupId": groupId.map(JSONValue.string) ?? .null, "targetOrder": .number(Double(order)),
        ]), server: server)
    }

    func moveGroup(_ id: String, to parentId: String?, order: Int, server: URL) async throws {
        _ = try await api.put("library/layers/groups/\(id)/move", body: JSONValue.object([
            "targetParentGroupId": parentId.map(JSONValue.string) ?? .null, "targetOrder": .number(Double(order)),
        ]), server: server)
    }
}
