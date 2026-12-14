import Foundation
import ParchmentKit

/// `identity-reset.service.ts`: proving it's you, then erasing the encrypted data and the keys on the server.
struct IdentityResetService {
    var api: ApiClient = .shared

    func stepUp(email: Bool = false, server: URL) async throws -> StepUpService.Challenge {
        try await StepUpService(api: api).begin("users/me/identity/reset/step-up", email: email, server: server)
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
