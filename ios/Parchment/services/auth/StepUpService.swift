import Foundation
import ParchmentKit

/// `step-up.service.ts`: the server asks for a fresh passkey assertion, or emails a code, before a destructive action.
struct StepUpService {
    var api: ApiClient = .shared

    enum Challenge {
        case passkey(WebAuthn.RequestOptions)
        case email
    }

    func begin(_ path: String, email: Bool = false, server: URL) async throws -> Challenge {
        struct Response: Decodable { var method: String; var options: WebAuthn.RequestOptions? }
        let body: [String: String] = email ? ["method": "email"] : [:]
        let response: Response = try await api.post(path, body: body, server: server)
        if response.method == "passkey", let options = response.options { return .passkey(options) }
        return .email
    }
}
