import Foundation
import ParchmentKit

/// Port of `key-storage.ts`'s storage half. The seed sits in the Keychain as a v2 envelope under a key
/// from the server's per-device wrap secret, so "Sign out other devices" revokes it. The secret is kept
/// beside it, so the seed still opens offline; the next online launch notices a revocation.
final class SeedStorage {
    static let wrapContext = "parchment-seed-wrap-v1"

    private let api: ApiClient
    private let secure: SecureStore
    private let deviceId: () -> String
    private let random: RandomSource

    init(api: ApiClient = .shared, secure: SecureStore = KeychainSecureStore(), deviceId: @escaping () -> String = { DeviceId.get() },
         random: RandomSource = SystemRandom()) {
        self.api = api
        self.secure = secure
        self.deviceId = deviceId
        self.random = random
    }

    func store(_ seed: Data, account: AccountSession) async throws {
        let secret = try await fetchSecret(server: account.server)
        let envelope = try CryptoEnvelope.seal(seed, key: wrapKey(secret), aad: aad(), random: random)
        secure.set(secret, .wrapSecret, account: account.accountId)
        secure.set(envelope, .seed, account: account.accountId)
    }

    /// With the stored secret, so it works offline. A seed that won't open is deleted.
    func load(accountId: String) -> Data? {
        guard let envelope = secure.data(.seed, account: accountId), let secret = secure.data(.wrapSecret, account: accountId) else { return nil }
        guard let seed = try? CryptoEnvelope.open(envelope, key: wrapKey(secret), aad: aad()), seed.count == 32 else {
            clear(accountId: accountId)
            return nil
        }
        return seed
    }

    /// True when the server's secret changed: another device signed this one out, so the seed goes.
    /// Not reaching the server proves nothing.
    func checkRevoked(account: AccountSession) async -> Bool {
        guard let stored = secure.data(.wrapSecret, account: account.accountId),
              let current = try? await fetchSecret(server: account.server), current != stored
        else { return false }
        clear(accountId: account.accountId)
        return true
    }

    func clear(accountId: String) {
        secure.set(nil, .seed, account: accountId)
        secure.set(nil, .wrapSecret, account: accountId)
    }

    private struct Secret: Decodable { var secret: String }

    private func fetchSecret(server: URL) async throws -> Data {
        let response: Secret = try await api.get("users/me/devices/\(deviceId())/wrap-secret", server: server)
        guard let secret = Data(base64Encoded: response.secret) else { throw EnvelopeError.badBase64 }
        return secret
    }

    private func wrapKey(_ secret: Data) -> Data {
        KeyDerivation.hkdf(secret, info: Self.wrapContext)
    }

    private func aad() -> AAD {
        AAD(userId: deviceId(), recordType: "seed-wrap", recordId: "local", keyContext: Self.wrapContext)
    }
}
