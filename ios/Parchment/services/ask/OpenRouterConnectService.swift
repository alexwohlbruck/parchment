import Foundation
import ParchmentKit

/// `openrouter-connect.service.ts`: trades OpenRouter's code for the user's own key and saves it as their integration.
/// The browser round trip is the view's, through the system's web authentication session.
final class OpenRouterConnectService {
    static let shared = OpenRouterConnectService()

    enum Failure: Error { case state, exchange }

    private let api: ApiClient
    private let session: URLSession

    init(api: ApiClient = .shared, session: URLSession = .shared) {
        self.api = api
        self.session = session
    }

    /// Only where the app can claim the callback: the hosted web origin.
    static func isOffered(server: URL) -> Bool { server == ServerPreset.production.url }

    static func callbackURL(server: URL) -> URL {
        ServerPreset.webOrigin(for: server).appending(path: OpenRouterPkce.callbackPath)
    }

    func complete(callback: URL, state: String, verifier: String) async throws {
        guard let code = OpenRouterPkce.code(from: callback, state: state) else { throw Failure.state }
        var request = URLRequest(url: OpenRouterPkce.exchangeURL)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONSerialization.data(withJSONObject: ["code": code, "code_verifier": verifier, "code_challenge_method": "S256"])
        let (data, response) = try await session.data(for: request)
        guard (response as? HTTPURLResponse)?.statusCode == 200,
              let key = (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["key"] as? String
        else { throw Failure.exchange }
        let body: JSONValue = ["integrationId": "openrouter", "config": ["apiKey": .string(key)],
                               "capabilities": [["id": "languageModel", "active": true]], "scheme": "server-key", "scope": "user"]
        let _: JSONValue = try await api.post("integrations", body: body)
        AskStore.shared.access = nil
        await AskService.shared.loadAccess(fresh: true)
    }
}
