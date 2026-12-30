import Foundation
import ParchmentKit

/// The integration catalog and editor's calls, as the web's `integrations.service.ts`.
protocol IntegrationsService: Sendable {
    func available() async throws -> [IntegrationDefinition]
    func configured() async throws -> [ConfiguredIntegration]
    /// A server-key record with its full config, for the editor.
    func detail(_ id: String) async throws -> ConfiguredIntegration
    func create(_ request: IntegrationCreate) async throws -> ConfiguredIntegration
    func update(_ id: String, config: [String: String]?, capabilities: [ConfiguredIntegration.Capability]) async throws
    func delete(_ id: String) async throws
    func dependents(_ id: String) async throws -> [IntegrationDependent]
    func test(_ integrationId: String, config: [String: String]) async throws -> IntegrationTestResult
    func openRouterModels() async throws -> [LanguageModelOption]
}

nonisolated struct IntegrationCreate: Encodable, Sendable {
    var integrationId: String
    var config: [String: String]
    var capabilities: [ConfiguredIntegration.Capability]
    var scheme: String?
    var scope: IntegrationScope?
}

struct LiveIntegrationsService: IntegrationsService {
    var api: ApiClient = .shared

    private struct Update: Encodable {
        let config: [String: String]?
        let capabilities: [ConfiguredIntegration.Capability]
    }

    private struct Test: Encodable { let integrationId: String; let config: [String: String] }

    func available() async throws -> [IntegrationDefinition] { try await api.get("integrations/available") }
    func configured() async throws -> [ConfiguredIntegration] { try await api.get("integrations/configured") }
    func detail(_ id: String) async throws -> ConfiguredIntegration { try await api.get("integrations/\(id.pathEscaped)") }
    func create(_ request: IntegrationCreate) async throws -> ConfiguredIntegration { try await api.post("integrations", body: request) }

    func update(_ id: String, config: [String: String]?, capabilities: [ConfiguredIntegration.Capability]) async throws {
        try await api.put("integrations/\(id.pathEscaped)", body: Update(config: config, capabilities: capabilities))
    }

    func delete(_ id: String) async throws { try await api.delete("integrations/\(id.pathEscaped)") }
    func dependents(_ id: String) async throws -> [IntegrationDependent] { try await api.get("integrations/\(id.pathEscaped)/dependents") }

    func test(_ integrationId: String, config: [String: String]) async throws -> IntegrationTestResult {
        try await api.post("integrations/test", body: Test(integrationId: integrationId, config: config))
    }

    func openRouterModels() async throws -> [LanguageModelOption] { try await api.get("integrations/openrouter/models") }
}
