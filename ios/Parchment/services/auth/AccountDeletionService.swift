import Foundation
import ParchmentKit

/// `account-deletion.service.ts`: the step-up, then `DELETE /users/me`, which removes the account and everything in it.
struct AccountDeletionService {
    var api: ApiClient = .shared

    func stepUp(email: Bool = false, server: URL) async throws -> StepUpService.Challenge {
        try await StepUpService(api: api).begin("users/me/delete/step-up", email: email, server: server)
    }

    func delete(code: String?, passkey: WebAuthn.AuthenticationCredential?, server: URL) async throws {
        struct Body: Encodable {
            var confirm = "delete-my-account"
            var code: String?
            var passkey: WebAuthn.AuthenticationCredential?
        }
        try await api.delete("users/me", body: Body(code: code, passkey: passkey), server: server)
    }
}
