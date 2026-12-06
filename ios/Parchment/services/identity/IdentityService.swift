import Foundation

/// Port of `identity.service.ts`'s server calls. Each names the account's server.
final class IdentityService {
    enum Failure: LocalizedError, Equatable {
        case alreadyHasKeys

        var errorDescription: String? {
            String(localized: "settings.identity.recoveryKey.setup.alreadyHasKeys")
        }
    }

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func identity(server: URL) async throws -> Identity {
        try await api.get("users/me/identity", server: server)
    }

    /// A 409 means the account already has other keys.
    func registerKeys(_ keys: IdentityKeys, server: URL) async throws {
        struct Body: Encodable { var signingKey: String, encryptionKey: String }
        do {
            try await api.put("users/me/keys", body: Body(signingKey: keys.signingPublicKeyBase64, encryptionKey: keys.encryptionPublicKeyBase64),
                              server: server)
        } catch ApiError.status(409, _) {
            throw Failure.alreadyHasKeys
        }
    }

    /// The handle the server gives back.
    func updateAlias(_ alias: String, server: URL) async throws -> String {
        struct Response: Decodable { var handle: String }
        let response: Response = try await api.patch("users/me/alias", body: ["alias": alias], server: server)
        return response.handle
    }

    func isAliasAvailable(_ alias: String, server: URL) async throws -> Bool {
        struct Response: Decodable { var available: Bool }
        let response: Response = try await api.get("users/alias/check", query: ["alias": alias], server: server)
        return response.available
    }

    /// The user id a slot signature binds, from the session itself.
    func sessionUserId(server: URL) async throws -> String {
        guard let current: CurrentSession = try await api.getIfPresent("auth/sessions/current", server: server) else {
            throw ApiError.status(401, message: nil)
        }
        return current.user.id
    }
}
