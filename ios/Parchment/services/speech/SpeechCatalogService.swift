import Foundation
import ParchmentKit

nonisolated struct SpeechVoice: Codable, Equatable, Identifiable, Sendable {
    var id: String
    var name: String
    var language: String
    var gender: String?
}

/// `GET /speech`: the server's voices, for Settings' voice picker.
final class SpeechCatalogService {
    static let shared = SpeechCatalogService()

    private nonisolated struct Catalog: Decodable {
        var voices: [SpeechVoice] = []
    }

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    /// The voices that speak the app's language.
    func voices(language: String) async -> [SpeechVoice] {
        guard let catalog: Catalog = try? await api.get("/speech") else { return [] }
        let base = language.split(separator: "-").first.map(String.init) ?? language
        return catalog.voices.filter { $0.language.split(separator: "-").first.map(String.init) == base }
    }
}
