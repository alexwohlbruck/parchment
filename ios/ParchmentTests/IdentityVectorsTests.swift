import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

/// One test per vector in the web's `vectors.json`, by the rules in 13 · *Test vectors*. CryptoKit's
/// Ed25519 is randomized, so signatures are checked by verifying both the expected one and our own.
struct IdentityVectorsTests {
    nonisolated struct Vector: CustomTestStringConvertible, Sendable {
        let index: Int
        var name: String { input.plainVector["name"]?.stringValue ?? "" }
        var kind: String { input.plainVector["kind"]?.stringValue ?? "" }
        var testDescription: String { name }
        var input: Box { Box(index: index) }

        struct Box: Sendable {
            let index: Int
            var plainVector: JSONValue { IdentityVectors.all[index] }
            var ordered: OrderedJSON { IdentityVectors.ordered[index] }
        }
    }

    nonisolated static let skipped: Set<String> = []
    nonisolated static let vectors = IdentityVectors.all.indices.map(Vector.init).filter { !skipped.contains($0.kind) }

    static let kinds: Set<String> = [
        "base64", "hkdf", "x25519", "ed25519", "aes-256-gcm", "recovery-words", "seed-keys", "collection-key", "aad-encoding",
        "envelope-v2", "legacy-v1-blob", "personal-blob", "metadata-field", "collection-metadata", "collection-metadata-legacy-context",
        "collection-point", "sealed-record", "static-dh", "collection-share", "prf-salt", "passkey-slot", "device-transfer",
        "safety-number", "compare-bytes", "canonical-json", "signable-v1", "signable-v2", "relationship-id", "friend-share-v2",
        "device-record",
    ]

    @Test func everyKindHasAVectorAndARunner() {
        let covered = Set(IdentityVectors.all.compactMap { $0["kind"]?.stringValue })
        #expect(Self.kinds.subtracting(covered).isEmpty)
        #expect(covered.subtracting(Self.kinds).subtracting(Self.skipped).isEmpty)
    }

    @Test(arguments: vectors)
    func vector(_ vector: Vector) throws {
        let v = vector.input.plainVector
        let input = v["input"]!, expected = v["expected"]!
        let ordered = vector.input.ordered["input"]!
        let random = QueuedRandom(input["random"]?.arrayValue?.compactMap(\.stringValue) ?? [])
        func hex(_ key: String) -> Data { Data(hex: input[key]!.stringValue!) }
        func str(_ key: String) -> String { input[key]!.stringValue! }
        func exp(_ key: String) -> String? { expected[key]?.stringValue }
        func json(_ key: String) -> String { ordered[key]!.text! }

        switch vector.kind {
        case "base64":
            let encoded = hex("bytes").base64EncodedString()
            #expect(encoded == exp("base64"))
            #expect(Data(base64Encoded: encoded)?.hex == exp("decoded"))
        case "hkdf":
            let okm = KeyDerivation.hkdf(hex("ikm"), salt: input["salt"].map { Data(hex: $0.stringValue!) } ?? Data(), info: hex("info"),
                                         length: Int(input["length"]!.numberValue!))
            #expect(okm.hex == exp("okm"))
        case "x25519":
            #expect(try FriendEncryption.publicKey(encryptionPrivateKey: hex("privateKey")).hex == exp("publicKey"))
            #expect(try FriendEncryption.sharedSecret(privateKey: hex("privateKey"), publicKey: hex("peerPublicKey")).hex == exp("sharedSecret"))
        case "ed25519":
            let publicKey = try Signing.publicKey(signingPrivateKey: hex("privateKey"))
            #expect(publicKey.hex == exp("publicKey"))
            let expectedSignature = Data(hex: exp("signature")!).base64EncodedString()
            #expect(Signing.verify(str("message"), signature: expectedSignature, publicKey: publicKey))
            #expect(Signing.verify(str("message"), signature: try Signing.sign(str("message"), privateKey: hex("privateKey")), publicKey: publicKey))
        case "aes-256-gcm":
            let pair = FriendEncryption.SealedPair(ciphertext: hex("ciphertextAndTag").base64EncodedString(), nonce: hex("nonce").base64EncodedString())
            #expect(Data(try FriendEncryption.decrypt(pair, key: hex("key")).utf8).hex == exp("plaintext"))
        case "recovery-words":
            let words = RecoveryWords.words(seed: hex("seed")).joined(separator: " ")
            #expect(words == exp("words"))
            #expect(try RecoveryWords.parse(words).hex == exp("seed"))
        case "seed-keys":
            let seed = hex("seed")
            let keys = try KeyDerivation.keys(seed: seed)
            #expect(keys.signingPrivateKey.hex == exp("signingPrivateKey"))
            #expect(keys.signingPublicKeyBase64 == exp("signingPublicKey"))
            #expect(keys.encryptionPrivateKey.hex == exp("encryptionPrivateKey"))
            #expect(keys.encryptionPublicKeyBase64 == exp("encryptionPublicKey"))
            #expect(KeyDerivation.personalKey(seed: seed).hex == exp("personalKey"))
            #expect(KeyDerivation.metadataKey(seed: seed).hex == exp("metadataKey"))
        case "collection-key":
            #expect(KeyDerivation.collectionKey(seed: hex("seed"), collectionId: str("collectionId"),
                                                version: Int(input["keyVersion"]!.numberValue!)).hex == exp("key"))
        case "aad-encoding":
            #expect(try input["aad"]!.decode(AADFields.self)!.aad.encoded().hex == exp("bytes"))
        case "envelope-v2":
            let aad = input["aad"]!.decode(AADFields.self)!.aad
            let envelope = try CryptoEnvelope.sealString(str("plaintext"), key: hex("key"), aad: aad, random: random)
            #expect(envelope == exp("envelope"))
            #expect(try CryptoEnvelope.openString(envelope, key: hex("key"), aad: aad) == exp("opened"))
        case "legacy-v1-blob":
            let pair = try FriendEncryption.encrypt(str("plaintext"), key: hex("key"), random: random)
            #expect(pair.ciphertext == exp("ciphertext") && pair.nonce == exp("nonce"))
            #expect(try FriendEncryption.decrypt(pair, key: hex("key")) == exp("opened"))
        case "personal-blob":
            let key = KeyDerivation.personalKey(seed: hex("seed"))
            let aad = LibraryCrypto.personalBlobAAD(userId: str("userId"), blobType: str("blobType"))
            let envelope = try CryptoEnvelope.sealString(json("value"), key: key, aad: aad, random: random)
            try expectEnvelope(envelope, expected: exp("envelope")!, opened: expected["opened"]!) {
                try JSONValue(text: CryptoEnvelope.openString($0, key: key, aad: aad))
            }
        case "metadata-field":
            let key = KeyDerivation.metadataKey(seed: hex("seed"))
            let aad = LibraryCrypto.metadataFieldAAD(userId: str("userId"), fieldName: str("fieldName"))
            let envelope = try CryptoEnvelope.sealString(str("plaintext"), key: key, aad: aad, random: random)
            #expect(envelope == exp("envelope"))
            #expect(try CryptoEnvelope.openString(envelope, key: key, aad: aad) == exp("opened"))
        case "collection-metadata":
            let source: LibraryCrypto.KeySource = input["key"] != nil ? .key(hex("key")) : .seed(hex("seed"))
            let version = Int(input["keyVersion"]!.numberValue!)
            let envelope = try LibraryCrypto.sealCollectionMetadata(json("metadata"), source: source, userId: str("userId"),
                                                                   collectionId: str("collectionId"), version: version, random: random)
            try expectEnvelope(envelope, expected: exp("envelope")!, opened: expected["opened"]!) {
                try LibraryCrypto.openCollectionMetadata($0, source: source, userId: str("userId"), collectionId: str("collectionId"), version: version)
            }
        case "collection-metadata-legacy-context":
            let seed = hex("seed")
            let version = Int(input["keyVersion"]!.numberValue!)
            let envelope = try CryptoEnvelope.sealString(json("metadata"), key: KeyDerivation.collectionKey(seed: seed, collectionId: str("collectionId"), version: version),
                                                         aad: input["legacyAad"]!.decode(AADFields.self)!.aad, random: random)
            try expectEnvelope(envelope, expected: exp("envelope")!, opened: expected["opened"]!) {
                try LibraryCrypto.openCollectionMetadata($0, source: .seed(seed), userId: str("userId"), collectionId: str("collectionId"), version: version)
            }
        case "collection-point":
            let version = Int(input["keyVersion"]!.numberValue!)
            let open = { (envelope: String) in
                try LibraryCrypto.openPoint(envelope, pointId: str("pointId"), source: .seed(hex("seed")), ownerUserId: str("ownerUserId"),
                                            collectionId: str("collectionId"), version: version)
            }
            let envelope = try LibraryCrypto.sealPoint(CollectionPoint(json: input["point"]!), pointId: str("pointId"), source: .seed(hex("seed")),
                                                       ownerUserId: str("ownerUserId"), collectionId: str("collectionId"), version: version, random: random)
            #expect(envelope == exp("encryptedData"))
            #expect(try open(exp("encryptedData")!) == CollectionPoint(json: expected["opened"]!))
            #expect(try open(envelope) == CollectionPoint(json: expected["opened"]!))
        case "sealed-record":
            let record = LibraryCrypto.Record(rawValue: str("record"))!
            let envelope = try LibraryCrypto.sealRecord(record, plaintext: json("value"), seed: hex("seed"), userId: str("userId"), id: str("id"), random: random)
            try expectEnvelope(envelope, expected: exp("envelope")!, opened: expected["opened"]!) {
                try LibraryCrypto.openRecord(record, envelope: $0, seed: hex("seed"), userId: str("userId"), id: str("id"))
            }
        case "static-dh":
            let sender = try KeyDerivation.keys(seed: hex("senderSeed")), recipient = try KeyDerivation.keys(seed: hex("recipientSeed"))
            let shared = try FriendEncryption.sharedSecret(privateKey: sender.encryptionPrivateKey, publicKey: recipient.encryptionPublicKey)
            #expect(FriendEncryption.aesKey(sharedSecret: shared, context: str("context")).hex == exp("aesKey"))
            let pair = try FriendEncryption.encryptForFriend(str("plaintext"), privateKey: sender.encryptionPrivateKey,
                                                             friendPublicKey: recipient.encryptionPublicKey, context: str("context"), random: random)
            #expect(pair.ciphertext == exp("ciphertext") && pair.nonce == exp("nonce"))
            #expect(try FriendEncryption.decryptFromFriend(pair, privateKey: recipient.encryptionPrivateKey, friendPublicKey: sender.encryptionPublicKey,
                                                           context: str("context")) == exp("opened"))
        case "collection-share":
            let owner = try KeyDerivation.keys(seed: hex("ownerSeed")), recipient = try KeyDerivation.keys(seed: hex("recipientSeed"))
            let version = input["keyVersion"]?.numberValue.map(Int.init)
            let share = CollectionShare(collectionId: str("collectionId"), scheme: str("scheme"),
                                        key: version.map { KeyDerivation.collectionKey(seed: hex("ownerSeed"), collectionId: str("collectionId"), version: $0) },
                                        keyVersion: version)
            let sealed = try share.seal(ownerPrivateKey: owner.encryptionPrivateKey, recipientPublicKey: recipient.encryptionPublicKey, random: random)
            #expect(sealed.ciphertext == exp("encryptedData") && sealed.nonce == exp("nonce"))
            let opened = try CollectionShare.open(sealed, recipientPrivateKey: recipient.encryptionPrivateKey, senderPublicKey: owner.encryptionPublicKey)
            #expect(opened == share)
            #expect(opened.key?.hex == expected["opened"]?["key"]?.stringValue)
        case "prf-salt":
            #expect(PasskeyPRF.salt.hex == exp("salt"))
        case "passkey-slot":
            let seed = hex("seed"), prf = hex("prfOutput")
            let keys = try KeyDerivation.keys(seed: seed)
            #expect(try PasskeyPRF.wrapKey(prfOutput: prf).hex == exp("wrapKey"))
            let slot = try PasskeyPRF.buildSlot(seed: seed, prfOutput: prf, userId: str("userId"), credentialId: str("credentialId"),
                                                signingPrivateKey: keys.signingPrivateKey, random: random)
            let webSlot = expected["slot"]!.decode(WrappedKeySlot.self)!
            #expect(slot.wrappedKm == webSlot.wrappedKm && slot.wrapAlgo == webSlot.wrapAlgo && slot.credentialId == webSlot.credentialId)
            #expect(PasskeyPRF.verify(webSlot, userId: str("userId"), signingPublicKey: keys.signingPublicKey))
            #expect(PasskeyPRF.verify(slot, userId: str("userId"), signingPublicKey: keys.signingPublicKey))
            #expect(try PasskeyPRF.unwrap(webSlot, prfOutput: prf, userId: str("userId")).hex == exp("unwrappedSeed"))
        case "device-transfer":
            let seed = hex("seed"), identity = try KeyDerivation.keys(seed: seed)
            let receiverPublic = try FriendEncryption.publicKey(encryptionPrivateKey: hex("receiverEphemeralPrivateKey"))
            let senderPublic = try FriendEncryption.publicKey(encryptionPrivateKey: hex("senderEphemeralPrivateKey"))
            #expect(receiverPublic.base64EncodedString() == exp("receiverEphemeralPublicKey"))
            #expect(DeviceTransfer.sas(receiverPublicKey: receiverPublic, senderPublicKey: senderPublic, sessionId: str("sessionId")) == exp("sas"))
            #expect(DeviceTransfer.sas(receiverPublicKey: senderPublic, senderPublicKey: receiverPublic, sessionId: str("sessionId")) == exp("sasSwapped"))
            let payload = try DeviceTransfer.seal(seed: seed, senderPrivateKey: hex("senderEphemeralPrivateKey"), receiverPublicKey: receiverPublic,
                                                  sessionId: str("sessionId"), identitySigningKey: identity.signingPrivateKey, random: random)
            let web = expected["payload"]!.decode(DeviceTransfer.Payload.self)!
            #expect(payload.senderEphemeralPub == web.senderEphemeralPub && payload.sealedSeed == web.sealedSeed)
            for candidate in [web, payload] {
                #expect(try DeviceTransfer.open(candidate, receiverPrivateKey: hex("receiverEphemeralPrivateKey"), sessionId: str("sessionId"),
                                                identityPublicKey: identity.signingPublicKey).hex == exp("openedSeed"))
            }
        case "safety-number":
            let a = try KeyDerivation.keys(seed: hex("seedA")).signingPublicKey, b = try KeyDerivation.keys(seed: hex("seedB")).signingPublicKey
            #expect(SafetyNumber.derive(a, b) == exp("number"))
            #expect(SafetyNumber.derive(b, a) == exp("swapped"))
        case "compare-bytes":
            #expect(Signing.compare(hex("a"), hex("b")).signum() == Int(expected["sign"]!.numberValue!))
        case "canonical-json":
            if let error = exp("error") {
                #expect(error == "NonCanonicalJsonError")
                let value = vector.input.ordered["input"]!["value"]!
                #expect(value.containsLoneSurrogate || (try? CanonicalJSON.string(value.plain)) == nil)
            } else {
                #expect(try CanonicalJSON.string(input["value"]!) == exp("json"))
            }
        case "signable-v1":
            let keys = try KeyDerivation.keys(seed: hex("seed"))
            let message = try Signing.signableMessage(type: str("type"), payload: input["payload"]!.objectValue!)
            #expect(message == exp("message"))
            #expect(Signing.verify(message, signature: exp("signature")!, publicKey: keys.signingPublicKey))
            #expect(Signing.verify(message, signature: try Signing.sign(message, privateKey: keys.signingPrivateKey), publicKey: keys.signingPublicKey))
        case "signable-v2":
            let keys = try KeyDerivation.keys(seed: hex("seed"))
            let e = input["envelope"]!
            let message = try CanonicalJSON.clientSignableV2(
                protocolVersion: Int(e["protocol_version"]!.numberValue!), messageType: e["message_type"]!.stringValue!,
                messageVersion: Int(e["message_version"]!.numberValue!), from: e["from"]!.stringValue!, to: e["to"]!.stringValue!,
                nonce: e["nonce"]!.stringValue!, timestamp: e["timestamp"]!.stringValue!, payload: e["payload"]!.objectValue!)
            #expect(message == exp("message"))
            #expect(Signing.verify(message, signature: exp("signature")!, publicKey: keys.signingPublicKey))
        case "relationship-id":
            #expect(FriendShare.relationshipId(str("a"), str("b")) == exp("id"))
            #expect(FriendShare.relationshipId(str("b"), str("a")) == exp("swapped"))
        case "device-record":
            let seed = hex("seed"), userId = str("userId"), deviceId = str("deviceId")
            #expect(DeviceEncryption.key(seed: seed).hex == exp("key"))
            if str("record") == "device-info" {
                let info = DeviceEncryption.Info(name: input["value"]!["name"]!.stringValue!, model: input["value"]!["model"]!.stringValue!)
                let envelope = try DeviceEncryption.sealInfo(info, seed: seed, userId: userId, deviceId: deviceId, random: random)
                try expectEnvelope(envelope, expected: exp("envelope")!, opened: expected["opened"]!) {
                    try JSONValue(text: DeviceEncryption.openInfo($0, seed: seed, userId: userId, deviceId: deviceId).jsonText)
                }
            } else {
                let nonce = str("nonce")
                let location = try #require(LocationData(json: json("value")))
                let envelope = try DeviceEncryption.sealLocation(location, seed: seed, userId: userId, deviceId: deviceId, nonce: nonce,
                                                                 random: random)
                try expectEnvelope(envelope, expected: exp("envelope")!, opened: expected["opened"]!) {
                    let opened = try DeviceEncryption.openLocation($0, seed: seed, userId: userId, deviceId: deviceId, nonce: nonce)
                    return try JSONValue(text: opened?.jsonText ?? "null")
                }
                #expect(throws: (any Error).self) {
                    try DeviceEncryption.openLocation(envelope, seed: seed, userId: userId, deviceId: deviceId, nonce: "2026-01-02T03:04:06.000Z")
                }
            }
        case "friend-share-v2":
            let sender = try KeyDerivation.keys(seed: hex("senderSeed")), recipient = try KeyDerivation.keys(seed: hex("recipientSeed"))
            let b = input["binding"]!
            let binding = FriendShare.Binding(senderId: b["senderId"]!.stringValue!, recipientId: b["recipientId"]!.stringValue!,
                                              relationshipId: b["relationshipId"]!.stringValue!, timestamp: b["timestamp"]!.stringValue!)
            let webBlob = exp("blob")!
            #expect(try FriendShare.decrypt(webBlob, encryptionPrivateKey: recipient.encryptionPrivateKey,
                                            senderSigningKey: sender.signingPublicKey, binding: binding) == exp("opened"))
            let ours = try FriendShare.encrypt(str("plaintext"), signingPrivateKey: sender.signingPrivateKey,
                                               recipientEncryptionKey: recipient.encryptionPublicKey, binding: binding, random: random)
            let web = Data(base64Encoded: webBlob)!, mine = Data(base64Encoded: ours)!
            #expect(mine.count == web.count && mine.dropLast(64) == web.dropLast(64))
            #expect(try FriendShare.decrypt(ours, encryptionPrivateKey: recipient.encryptionPrivateKey,
                                            senderSigningKey: sender.signingPublicKey, binding: binding) == exp("opened"))
        default:
            Issue.record("no runner for \(vector.kind)")
        }
    }

    /// Opening the web's envelope must give `opened`; ours, sealed with the same nonce, must open to it too.
    /// Byte-identical envelopes are expected, since the plaintext keeps the web's field order.
    private func expectEnvelope(_ ours: String, expected: String, opened: JSONValue, open: (String) throws -> JSONValue) throws {
        #expect(try open(expected) == opened)
        #expect(try open(ours) == opened)
        #expect(ours == expected)
    }
}

struct RecoveryWordsTests {
    private let words = "abandon amount liar amount expire adjust cage candy arch gather drum bullet absurd math era live bid rhythm alien crouch range attend journey unaware"

    @Test func eachProblemHasItsOwnError() {
        #expect(throws: RecoveryWords.Problem.oldKey) { try RecoveryWords.parse("+UYKxog/HBcEX4Vg00QkJWzmn1bbv9UfvdgPlROBMcI=") }
        #expect(throws: RecoveryWords.Problem.unknownWord("amout")) { try RecoveryWords.parse(words.replacingOccurrences(of: "amount", with: "amout")) }
        #expect(throws: RecoveryWords.Problem.wordCount) { try RecoveryWords.parse(words.split(separator: " ").dropLast().joined(separator: " ")) }
        var swapped = words.split(separator: " ").map(String.init)
        swapped.swapAt(0, 1)
        #expect(throws: RecoveryWords.Problem.checksum) { try RecoveryWords.parse(swapped.joined(separator: " ")) }
    }

    @Test func wordsPastedWithNumbersAndLineBreaksParse() throws {
        let numbered = words.split(separator: " ").enumerated().map { "\($0 + 1). \($1.uppercased())" }.joined(separator: ",\n")
        #expect(try RecoveryWords.parse(numbered).hex == "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f")
    }

    @Test func theWordCheckTrimsAndIgnoresCase() {
        #expect(RecoveryWords.same(typed: "  Amount ", word: "amount"))
        #expect(!RecoveryWords.same(typed: "amounts", word: "amount"))
    }

    @Test func aliasesAreThreeToThirtyWordCharacters() {
        #expect(Handle.isValidAlias("ab_c9"))
        #expect(!Handle.isValidAlias("ab"))
        #expect(!Handle.isValidAlias(String(repeating: "a", count: 31)))
        #expect(!Handle.isValidAlias("bad-name"))
    }
}
