import Foundation
import ParchmentKit

/// The `POST /users/me/revocations/flush` body: one `RELATIONSHIP_REVOKE` per queued peer, signed with the current key.
nonisolated enum Revocations {
    struct Item: Encodable, Equatable {
        var peerHandle: String
        var signature: String
        var nonce: String
        var timestamp: String
        var messageVersion = 1
    }

    static func items(peers: [String], from handle: String, signingPrivateKey: Data, now: Date = .now,
                      random: RandomSource = SystemRandom()) throws -> [Item] {
        try peers.map { peer in
            let envelope = try FederationEnvelope.sign(.revoke, from: handle, to: peer, signingPrivateKey: signingPrivateKey, now: now, random: random)
            return Item(peerHandle: peer, signature: envelope.signature, nonce: envelope.nonce, timestamp: envelope.timestamp)
        }
    }
}
