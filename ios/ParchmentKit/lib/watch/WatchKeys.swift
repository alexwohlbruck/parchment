import CryptoKit
import Foundation

/// The read keys a phone hands its watch (31m): enough to open friends' locations, private collections and synced
/// recents. Never the seed, never the signing key.
public nonisolated struct WatchKeyBundle: Codable, Equatable, Sendable {
    public struct CollectionKey: Codable, Equatable, Sendable {
        public var collectionId: String
        public var version: Int
        public var key: Data
        /// The collection's owner, whose id its envelopes are bound to.
        public var ownerId: String

        public init(collectionId: String, version: Int, key: Data, ownerId: String) {
            self.collectionId = collectionId
            self.version = version
            self.key = key
            self.ownerId = ownerId
        }
    }

    /// A friend's signing key as the phone pinned it, so the watch checks their locations against the same key.
    public struct FriendKey: Codable, Equatable, Sendable {
        public var handle: String
        public var name: String?
        public var signingKey: Data

        public init(handle: String, name: String?, signingKey: Data) {
            self.handle = handle
            self.name = name
            self.signingKey = signingKey
        }
    }

    public var userId: String
    public var handle: String
    public var encryptionPrivateKey: Data
    public var personalKey: Data
    public var metadataKey: Data
    public var collectionKeys: [CollectionKey]
    public var friendKeys: [FriendKey]
    public var kmVersion: Int

    public init(userId: String, handle: String, encryptionPrivateKey: Data, personalKey: Data, metadataKey: Data,
                collectionKeys: [CollectionKey], friendKeys: [FriendKey], kmVersion: Int) {
        self.userId = userId
        self.handle = handle
        self.encryptionPrivateKey = encryptionPrivateKey
        self.personalKey = personalKey
        self.metadataKey = metadataKey
        self.collectionKeys = collectionKeys
        self.friendKeys = friendKeys
        self.kmVersion = kmVersion
    }

    /// Derived from the seed on the phone; the seed itself stays there.
    public init(seed: Data, userId: String, handle: String, collectionKeys: [CollectionKey], friendKeys: [FriendKey], kmVersion: Int) throws {
        self.init(userId: userId, handle: handle, encryptionPrivateKey: try KeyDerivation.keys(seed: seed).encryptionPrivateKey,
                  personalKey: KeyDerivation.personalKey(seed: seed), metadataKey: KeyDerivation.metadataKey(seed: seed),
                  collectionKeys: collectionKeys, friendKeys: friendKeys, kmVersion: kmVersion)
    }

    public func collectionKey(_ collectionId: String, version: Int) -> CollectionKey? {
        collectionKeys.first { $0.collectionId == collectionId && $0.version == version }
    }

    public func friendKey(_ handle: String) -> FriendKey? {
        friendKeys.first { Handle.canonical($0.handle) == Handle.canonical(handle) }
    }
}

/// A sealed bundle as it crosses the paired link: sealed to the watch's link key and signed with the identity key.
public nonisolated struct WatchKeyEnvelope: Codable, Equatable, Sendable {
    public var senderEphemeralPub: String
    public var sealed: String
    public var signature: String

    public init(senderEphemeralPub: String, sealed: String, signature: String) {
        self.senderEphemeralPub = senderEphemeralPub
        self.sealed = sealed
        self.signature = signature
    }
}

/// Why a watch drops its keys.
public nonisolated enum WatchKeyWipe: String, Codable, Sendable {
    case signedOut, sessionRevoked, unpaired, turnedOff, keysRotated
}

/// Sealing and opening the bundle, after 13i's device transfer: an ephemeral X25519 key per bundle, HKDF, the v2
/// envelope bound to the watch and both keys, and an Ed25519 signature the watch checks against the published identity.
public nonisolated enum WatchKeys {
    public static let keyContext = "parchment-watch-keys-v1"
    public static let recordType = "watch-key-bundle"

    public enum Failure: Error, Equatable {
        case badSignature
        case wrongIdentity
        case unreadable
    }

    public static func seal(_ bundle: WatchKeyBundle, receiverPublicKey: Data, deviceId: String, identitySigningKey: Data,
                            random: RandomSource = SystemRandom()) throws -> WatchKeyEnvelope {
        let ephemeral = try Curve25519.KeyAgreement.PrivateKey(rawRepresentation: random.bytes(32))
        let senderPublic = ephemeral.publicKey.rawRepresentation.base64EncodedString()
        let receiverPublic = receiverPublicKey.base64EncodedString()
        let shared = try ephemeral.sharedSecretFromKeyAgreement(with: .init(rawRepresentation: receiverPublicKey))
        let key = KeyDerivation.hkdf(shared.withUnsafeBytes { Data($0) }, info: keyContext)
        let plaintext = String(decoding: try JSONEncoder().encode(bundle), as: UTF8.self)
        let sealed = try CryptoEnvelope.sealString(plaintext, key: key, aad: aad(deviceId: deviceId, receiver: receiverPublic, sender: senderPublic),
                                                   random: random)
        let signature = try Signing.sign(try signable(deviceId: deviceId, receiver: receiverPublic, sender: senderPublic, sealed: sealed),
                                         privateKey: identitySigningKey)
        return WatchKeyEnvelope(senderEphemeralPub: senderPublic, sealed: sealed, signature: signature)
    }

    /// Checks the signature before any key agreement, then that the encryption key opened is the published one.
    public static func open(_ envelope: WatchKeyEnvelope, receiverPrivateKey: Data, deviceId: String, identitySigningKey: Data,
                            identityEncryptionKey: Data) throws -> WatchKeyBundle {
        let receiverPublic = try FriendEncryption.publicKey(encryptionPrivateKey: receiverPrivateKey).base64EncodedString()
        let message = try signable(deviceId: deviceId, receiver: receiverPublic, sender: envelope.senderEphemeralPub, sealed: envelope.sealed)
        guard Signing.verify(message, signature: envelope.signature, publicKey: identitySigningKey),
              let senderPublic = Data(base64Encoded: envelope.senderEphemeralPub)
        else { throw Failure.badSignature }
        let key = KeyDerivation.hkdf(try FriendEncryption.sharedSecret(privateKey: receiverPrivateKey, publicKey: senderPublic), info: keyContext)
        guard let text = try? CryptoEnvelope.openString(envelope.sealed, key: key,
                                                        aad: aad(deviceId: deviceId, receiver: receiverPublic, sender: envelope.senderEphemeralPub)),
              let bundle = try? JSONDecoder().decode(WatchKeyBundle.self, from: Data(text.utf8))
        else { throw Failure.unreadable }
        guard try FriendEncryption.publicKey(encryptionPrivateKey: bundle.encryptionPrivateKey) == identityEncryptionKey else {
            throw Failure.wrongIdentity
        }
        return bundle
    }

    /// Keys from before a rotation open nothing new, so they go.
    public static func isCurrent(_ bundle: WatchKeyBundle, serverKmVersion: Int?) -> Bool {
        (serverKmVersion ?? 1) == bundle.kmVersion
    }

    private static func aad(deviceId: String, receiver: String, sender: String) -> AAD {
        AAD(userId: deviceId, recordType: recordType, recordId: "\(receiver)|\(sender)", keyContext: keyContext)
    }

    private static func signable(deviceId: String, receiver: String, sender: String, sealed: String) throws -> String {
        let digest = Data(SHA256.hash(data: Data(sealed.utf8))).base64EncodedString()
        return try Signing.signableMessage(type: recordType, payload: [
            "deviceId": .string(deviceId), "receiverPub": .string(receiver), "senderEphemeralPub": .string(sender), "sealedDigest": .string(digest),
        ])
    }
}
