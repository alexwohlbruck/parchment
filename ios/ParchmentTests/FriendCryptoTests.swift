import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

/// 22's byte formats beyond the vectors: tampering, the federation envelope, the pin store and the revocation flush.
struct FriendCryptoTests {
    let alice = try! KeyDerivation.keys(seed: Data(hex: "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"))
    let bob = try! KeyDerivation.keys(seed: Data(hex: "a0a1a2a3a4a5a6a7a8a9aaabacadaeafb0b1b2b3b4b5b6b7b8b9babbbcbdbebf"))
    let binding = FriendShare.Binding(sender: "alice@a.example", recipient: "bob@b.example", timestamp: "2026-01-02T03:04:05.000Z")

    private func sealed() throws -> String {
        try FriendShare.encrypt("{\"lat\":1,\"lng\":2,\"timestamp\":3}", signingPrivateKey: alice.signingPrivateKey,
                                recipientEncryptionKey: bob.encryptionPublicKey, binding: binding)
    }

    private func open(_ blob: String, binding: FriendShare.Binding? = nil, signer: Data? = nil) throws -> String {
        try FriendShare.decrypt(blob, encryptionPrivateKey: bob.encryptionPrivateKey, senderSigningKey: signer ?? alice.signingPublicKey,
                                binding: binding ?? self.binding)
    }

    @Test func roundTripsAndBindsCaseInsensitively() throws {
        let blob = try sealed()
        let shouting = FriendShare.Binding(sender: "Alice@A.example", recipient: "BOB@b.example", timestamp: binding.timestamp)
        #expect(try open(blob, binding: shouting) == "{\"lat\":1,\"lng\":2,\"timestamp\":3}")
    }

    @Test func everyFlippedByteFails() throws {
        let raw = Data(base64Encoded: try sealed())!
        for index in stride(from: 0, to: raw.count, by: 7) {
            var tampered = raw
            tampered[index] ^= 0x01
            #expect(throws: (any Error).self) { try open(tampered.base64EncodedString()) }
        }
    }

    @Test func aChangedBindingFails() throws {
        let blob = try sealed()
        for changed in [
            FriendShare.Binding(sender: "mallory@a.example", recipient: "bob@b.example", timestamp: binding.timestamp),
            FriendShare.Binding(sender: "alice@a.example", recipient: "carol@b.example", timestamp: binding.timestamp),
            FriendShare.Binding(sender: "alice@a.example", recipient: "bob@b.example", timestamp: "2026-01-02T03:04:06.000Z"),
        ] {
            #expect(throws: (any Error).self) { try open(blob, binding: changed) }
        }
    }

    @Test func anotherKeysSignatureFailsBeforeDecrypting() throws {
        let forged = try FriendShare.encrypt("{}", signingPrivateKey: bob.signingPrivateKey, recipientEncryptionKey: bob.encryptionPublicKey,
                                             binding: binding)
        #expect(throws: FriendShare.Failure.badSignature) { try open(forged) }
        #expect(throws: FriendShare.Failure.tooShort) { try open(Data(count: 125).base64EncodedString()) }
    }

    @Test func federationEnvelopeSignsTheV2Signable() throws {
        let now = try #require(ISODate.parse("2026-01-02T03:04:05.000Z"))
        let envelope = try FederationEnvelope.sign(.invite, from: "alice@a.example", to: "bob@b.example", signingPrivateKey: alice.signingPrivateKey,
                                                   now: now, random: QueuedRandom(["000102030405060708090a0b0c0d0e0f"]))
        #expect(envelope.nonce == "AAECAwQFBgcICQoLDA0ODw==")
        #expect(envelope.timestamp == "2026-01-02T03:04:05.000Z")
        let message = try FederationEnvelope.signable(.invite, from: "alice@a.example", to: "bob@b.example", nonce: envelope.nonce,
                                                      timestamp: envelope.timestamp)
        #expect(message == "{\"from\":\"alice@a.example\",\"message_type\":\"FRIEND_INVITE\",\"message_version\":1,\"nonce\":\"AAECAwQFBgcICQoLDA0ODw==\",\"payload\":{},\"protocol_version\":2,\"timestamp\":\"2026-01-02T03:04:05.000Z\",\"to\":\"bob@b.example\"}")
        #expect(Signing.verify(message, signature: envelope.signature, publicKey: alice.signingPublicKey))
    }

    @Test func pinPlaintextKeepsTheWebsFieldOrder() throws {
        let pin = FriendPin(handle: "Bob@B.example", signingKey: "s", encryptionKey: "e", firstSeenAt: 1_767_323_045_000, verified: true)
        #expect(pin.jsonText == "{\"handle\":\"Bob@B.example\",\"signingKey\":\"s\",\"encryptionKey\":\"e\",\"firstSeenAt\":1767323045000,\"verified\":true}")
        let stored = try JSONValue(text: KeyPinning.seal(["bob@b.example": pin], seed: Data(repeating: 7, count: 32)))
        #expect(Set(stored.objectValue!.keys) == ["ciphertext", "nonce", "version"])
        #expect(stored["version"]?.numberValue == 1)
        #expect(Data(base64Encoded: stored["nonce"]!.stringValue!)?.count == 12)
    }

    @Test func revocationItemsSignEachPeer() throws {
        let items = try Revocations.items(peers: ["bob@b.example", "carol@c.example"], from: "alice@a.example",
                                          signingPrivateKey: alice.signingPrivateKey)
        #expect(items.map(\.peerHandle) == ["bob@b.example", "carol@c.example"])
        for item in items {
            #expect(item.messageVersion == 1)
            let message = try FederationEnvelope.signable(.revoke, from: "alice@a.example", to: item.peerHandle, nonce: item.nonce,
                                                          timestamp: item.timestamp)
            #expect(Signing.verify(message, signature: item.signature, publicKey: alice.signingPublicKey))
        }
    }
}
