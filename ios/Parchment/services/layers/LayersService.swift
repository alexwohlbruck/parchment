import Foundation

/// Everything the layer list is built from, for one server.
nonisolated struct LayerSources: Codable, Equatable, Sendable {
    var server: URL
    /// The `integrationId`s configured on the server.
    var configuredIntegrations: [String]
    var templates: DefaultTemplates
    var state: [DefaultStateRow]
}

/// Fetches the default layer templates and the user's state for them, and keeps the last copy on disk.
final class LayersService {
    static let shared = LayersService()

    private let api: ApiClient
    private let cacheFile: URL

    init(
        api: ApiClient = .shared,
        cacheFile: URL = .applicationSupportDirectory.appending(path: "layers/sources.json")
    ) {
        self.api = api
        self.cacheFile = cacheFile
    }

    /// In `App.vue`'s order: the integrations, then the layers. The first two are public; signed out the
    /// defaults hold only the imagery templates, and there is no state.
    func fetch(server: URL, signedIn: Bool) async throws -> LayerSources {
        let integrations: [ConfiguredIntegration] = try await api.get("integrations/configured", server: server)
        async let templates: DefaultTemplates = api.get("library/layers/defaults", server: server)
        let state: [DefaultStateRow] = signedIn ? try await api.get("library/layers/default-state", server: server) : []
        let sources = LayerSources(
            server: server,
            configuredIntegrations: integrations.map(\.integrationId),
            templates: try await templates,
            state: state
        )
        try? save(sources)
        return sources
    }

    /// The cached copy, only for the server it came from: the templates' tile URLs name it.
    func cached(server: URL) -> LayerSources? {
        guard let data = try? Data(contentsOf: cacheFile),
              let sources = try? JSONDecoder().decode(LayerSources.self, from: data),
              sources.server == server
        else { return nil }
        return sources
    }

    func clearCache() {
        try? FileManager.default.removeItem(at: cacheFile)
    }

    private func save(_ sources: LayerSources) throws {
        try FileManager.default.createDirectory(at: cacheFile.deletingLastPathComponent(), withIntermediateDirectories: true)
        try JSONEncoder().encode(sources).write(to: cacheFile, options: .atomic)
    }
}
