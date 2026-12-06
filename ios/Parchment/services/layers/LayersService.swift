import Foundation

/// Everything the layer list is built from, for one server.
nonisolated struct LayerSources: Codable, Equatable, Sendable {
    var server: URL
    var availableIntegrations: [String]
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

    /// In `bootstrapAuthenticatedUser`'s order: the integrations, then the layers.
    func fetch(server: URL) async throws -> LayerSources {
        let integrations: [AvailableIntegration] = try await api.get("integrations/available", server: server)
        async let templates: DefaultTemplates = api.get("library/layers/defaults", server: server)
        async let state: [DefaultStateRow] = api.get("library/layers/default-state", server: server)
        let sources = LayerSources(
            server: server,
            availableIntegrations: integrations.map(\.id),
            templates: try await templates,
            state: try await state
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
