import Foundation
import ParchmentKit

/// Port of `personal-blob.service.ts`: one encrypted document per user and type, under the personal key.
final class PersonalBlobService {
    enum Failure: LocalizedError, Equatable {
        /// The keys moved on, on another device.
        case outOfSync
        /// The blob exists but this seed can't open it; distinct from a network error.
        case unreadable(String)

        var errorDescription: String? {
            switch self {
            case .outOfSync: String(localized: "friends.identity.staleTitle")
            case .unreadable: String(localized: "messages.unknownError")
            }
        }
    }

    private let api: ApiClient
    private let identity: IdentityService
    private let random: RandomSource
    /// The server's `kmVersion`, checked once per launch against this seed.
    private var kmVersion: (seed: Data, version: Int)?

    init(api: ApiClient = .shared, identity: IdentityService = IdentityService(), random: RandomSource = SystemRandom()) {
        self.api = api
        self.identity = identity
        self.random = random
    }

    func resetKeyVersion() {
        kmVersion = nil
    }

    /// Nil when there's no blob yet (204, or 404).
    func load(_ type: String, seed: Data, userId: String, server: URL) async throws -> JSONValue? {
        let envelope: BlobEnvelope?
        do {
            envelope = try await api.getIfPresent("users/me/blobs/\(type)", server: server)
        } catch ApiError.status(404, _) {
            return nil
        }
        guard let envelope else { return nil }
        do {
            return try JSONValue(text: CryptoEnvelope.openString(envelope.encryptedBlob, key: KeyDerivation.personalKey(seed: seed),
                                                                 aad: LibraryCrypto.personalBlobAAD(userId: userId, blobType: type)))
        } catch {
            throw Failure.unreadable(type)
        }
    }

    /// `plaintext` is the blob's JSON text. A 409 means the keys moved on.
    func save(_ type: String, plaintext: String, seed: Data, userId: String, server: URL) async throws {
        struct Body: Encodable { var encryptedBlob: String, nonce = "", kmVersion: Int }
        let envelope = try CryptoEnvelope.sealString(plaintext, key: KeyDerivation.personalKey(seed: seed),
                                                     aad: LibraryCrypto.personalBlobAAD(userId: userId, blobType: type), random: random)
        let version = try await keyVersion(seed: seed, server: server)
        do {
            try await api.put("users/me/blobs/\(type)", body: Body(encryptedBlob: envelope, kmVersion: version), server: server)
        } catch ApiError.status(409, _) {
            resetKeyVersion()
            throw Failure.outOfSync
        }
    }

    func delete(_ type: String, server: URL) async throws {
        do {
            try await api.delete("users/me/blobs/\(type)", server: server)
        } catch ApiError.status(404, _) {}
    }

    private func keyVersion(seed: Data, server: URL) async throws -> Int {
        if let kmVersion, kmVersion.seed == seed { return kmVersion.version }
        let current = try await identity.identity(server: server)
        guard current.signingKey == (try KeyDerivation.keys(seed: seed)).signingPublicKeyBase64 else { throw Failure.outOfSync }
        let version = current.kmVersion ?? 1
        kmVersion = (seed, version)
        return version
    }
}
