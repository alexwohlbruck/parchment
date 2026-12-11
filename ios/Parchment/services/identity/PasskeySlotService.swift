import Foundation
import ParchmentKit

/// Port of `passkey-slot.service.ts`: recovery slots on the server, and the unlock that opens one.
final class PasskeySlotService {
    enum Failure: LocalizedError, Equatable {
        case noIdentity, noSlots, noPrfOutput, noSlotForPasskey, badSignature, wrongIdentity

        var errorDescription: String? {
            switch self {
            case .noPrfOutput: String(localized: "settings.identity.recoveryKey.import.noPrfOutput")
            case .noSlotForPasskey: String(localized: "settings.identity.recoveryKey.import.noSlotForPasskey")
            case .noIdentity, .noSlots, .badSignature, .wrongIdentity: String(localized: "settings.identity.recoveryKey.import.unlockFailed")
            }
        }
    }

    private let api: ApiClient
    private let identity: IdentityService

    init(api: ApiClient = .shared, identity: IdentityService = IdentityService()) {
        self.api = api
        self.identity = identity
    }

    func slots(server: URL) async throws -> [WrappedKeySlot] {
        struct Response: Decodable { var slots: [WrappedKeySlot]? }
        do {
            let response: Response = try await api.get("users/me/wrapped-keys", server: server)
            return response.slots ?? []
        } catch ApiError.status(404, _) {
            return []
        }
    }

    /// Adds or replaces the credential's slot.
    func upload(_ slot: WrappedKeySlot, server: URL) async throws {
        try await api.post("users/me/wrapped-keys", body: slot, server: server)
    }

    /// Steps 1–7 of *Unlocking*: the seed comes back only when the slot is signed by the server's identity
    /// key and unwraps to that same identity. `userId` is the open account's, which its session vouched for.
    /// `assert` runs the PRF ceremony when nothing was prefetched.
    func unlock(server: URL, userId: String, prefetched: PrfAssertion?, assert: () async throws -> PrfAssertion) async throws -> Data {
        let serverIdentity = try await identity.identity(server: server)
        guard let signingKey = serverIdentity.signingKey, let signingPublicKey = Data(base64Encoded: signingKey) else { throw Failure.noIdentity }
        let slots = try await slots(server: server)
        guard !slots.isEmpty else { throw Failure.noSlots }

        let assertion = if let prefetched, slots.contains(where: { $0.credentialId == prefetched.credentialId }) {
            prefetched
        } else {
            try await assert()
        }
        guard let prfOutput = assertion.prfOutput else { throw Failure.noPrfOutput }
        guard let slot = slots.first(where: { $0.credentialId == assertion.credentialId }) else { throw Failure.noSlotForPasskey }

        guard PasskeyPRF.verify(slot, userId: userId, signingPublicKey: signingPublicKey) else { throw Failure.badSignature }
        let seed = try PasskeyPRF.unwrap(slot, prfOutput: prfOutput, userId: userId)
        guard try KeyDerivation.keys(seed: seed).signingPublicKeyBase64 == signingKey else { throw Failure.wrongIdentity }
        let api = api
        Task { _ = try? await api.post("users/me/wrapped-keys/\(slot.credentialId)/used", server: server) }
        return seed
    }
}
