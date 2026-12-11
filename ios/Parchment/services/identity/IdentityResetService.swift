import Foundation
import ParchmentKit

/// `identity-reset.service.ts`: proving it's you, then erasing the encrypted data and the keys on the server.
struct IdentityResetService {
    var api: ApiClient = .shared

    enum StepUp {
        case passkey(WebAuthn.RequestOptions)
        case email
    }

    /// The server picks the proof: a passkey when it can verify one, else an emailed code.
    func stepUp(email: Bool = false, server: URL) async throws -> StepUp {
        struct Response: Decodable { var method: String; var options: WebAuthn.RequestOptions? }
        let body: [String: String] = email ? ["method": "email"] : [:]
        let response: Response = try await api.post("users/me/identity/reset/step-up", body: body, server: server)
        if response.method == "passkey", let options = response.options { return .passkey(options) }
        return .email
    }

    func reset(code: String?, passkey: WebAuthn.AuthenticationCredential?, server: URL) async throws {
        struct Body: Encodable {
            var confirm = "erase-all-my-data"
            var code: String?
            var passkey: WebAuthn.AuthenticationCredential?
        }
        try await api.post("users/me/identity/reset", body: Body(code: code, passkey: passkey), server: server)
    }
}
