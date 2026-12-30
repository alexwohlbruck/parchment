import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

/// A stand-in for the identity endpoints, with state the flows change.
nonisolated final class FakeIdentityServer: @unchecked Sendable {
    let lock = NSLock()
    var signingKey: String?
    var encryptionKey: String?
    var handle: String? = "magellan@parchment.app"
    var wrapSecret = Data(repeating: 7, count: 32).base64EncodedString()
    var slots: [WrappedKeySlot] = []
    var blob: String?
    var keysStatus = 200
    var blobStatus = 204
    var bodies: [String: Data] = [:]

    static let userId = "user-test-alice"

    func reply(_ request: URLRequest) -> StubServer.Reply {
        lock.withLock {
            let path = request.url!.path()
            let body = request.httpBodyStream.map(Self.read) ?? request.httpBody
            if let body { bodies["\(request.httpMethod!) \(path)"] = body }
            func json(_ value: some Encodable) -> StubServer.Reply {
                .init(json: String(decoding: try! JSONEncoder().encode(value), as: UTF8.self))
            }
            switch (request.httpMethod!, path) {
            case ("GET", "/users/me/identity"):
                return json(Identity(handle: handle, signingKey: signingKey, encryptionKey: encryptionKey, kmVersion: 3, domain: "parchment.app"))
            case ("PUT", "/users/me/keys"):
                guard keysStatus == 200 else { return .init(status: keysStatus, json: #"{"message":"Conflict"}"#) }
                let keys = try! JSONDecoder().decode([String: String].self, from: body!)
                signingKey = keys["signingKey"]
                encryptionKey = keys["encryptionKey"]
                return .init(status: 204)
            case ("GET", let p) where p.hasSuffix("/wrap-secret"):
                return json(["secret": wrapSecret])
            case ("GET", "/users/me/wrapped-keys"):
                return json(["slots": slots])
            case ("POST", "/users/me/wrapped-keys"):
                slots.append(try! JSONDecoder().decode(WrappedKeySlot.self, from: body!))
                return .init(status: 201)
            case ("GET", "/auth/sessions/current"):
                return .init(json: #"{"user":{"id":"\#(Self.userId)","email":"a@b.c","firstName":null,"lastName":null,"alias":null,"picture":null}}"#)
            case ("GET", "/users/me/blobs/search-history"):
                guard let blob else { return .init(status: blobStatus) }
                return json(["encryptedBlob": blob, "nonce": ""])
            case ("PUT", "/users/me/blobs/search-history"):
                guard blobStatus != 409 else { return .init(status: 409, json: #"{"message":"Stale","kmVersion":4}"#) }
                blob = (try! JSONSerialization.jsonObject(with: body!) as! [String: Any])["encryptedBlob"] as? String
                return .init(status: 204)
            default:
                return .init(status: 204)
            }
        }
    }

    static func read(_ stream: InputStream) -> Data {
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            guard count > 0 else { break }
            data.append(buffer, count: count)
        }
        return data
    }
}

@MainActor
struct IdentityStoreTests {
    static let seedA = Data(hex: "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f")
    static let seedB = Data(hex: "a0a1a2a3a4a5a6a7a8a9aaabacadaeafb0b1b2b3b4b5b6b7b8b9babbbcbdbebf")
    static let wordsA = "abandon amount liar amount expire adjust cage candy arch gather drum bullet absurd math era live bid rhythm alien crouch range attend journey unaware"

    let server = FakeIdentityServer()
    let secure = MemorySecureStore()
    let paths = temporaryPaths()

    private func make() async throws -> (IdentityStore, AccountSession, SeedStorage) {
        let fake = server
        let (api, _) = StubServer.client { fake.reply($0) }
        let scope = AccountScope(paths: paths, secure: secure)
        let account = try #require(await scope.open(server: api.baseURL, userId: FakeIdentityServer.userId))
        let identityService = IdentityService(api: api)
        let seeds = SeedStorage(api: api, secure: secure, deviceId: { "device-test-1" })
        let store = IdentityStore(seeds: seeds, service: identityService, slots: PasskeySlotService(api: api, identity: identityService),
                                  blobs: PersonalBlobService(api: api, identity: identityService), auth: AuthService(api: api))
        return (store, account, seeds)
    }

    private func opened() async throws -> (IdentityStore, AccountSession, SeedStorage) {
        let (store, account, seeds) = try await make()
        await store.open(account)
        await store.initialized()
        return (store, account, seeds)
    }

    private func register(_ seed: Data) throws {
        let keys = try KeyDerivation.keys(seed: seed)
        server.signingKey = keys.signingPublicKeyBase64
        server.encryptionKey = keys.encryptionPublicKeyBase64
    }

    @Test func aNewAccountNeedsSetup() async throws {
        let (store, _, _) = try await opened()
        #expect(store.status == .needsSetup)
    }

    @Test func setupRegistersTheKeysAndKeepsTheSeedWrapped() async throws {
        let (store, account, seeds) = try await opened()
        store.startSetup(random: QueuedRandom(["000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"]))
        #expect(store.pendingWords?.joined(separator: " ") == Self.wordsA)
        try await store.completeSetup(checked: false)

        #expect(store.status == .ready)
        #expect(server.signingKey == (try KeyDerivation.keys(seed: Self.seedA)).signingPublicKeyBase64)
        #expect(seeds.load(accountId: account.accountId) == Self.seedA)
        #expect(secure.data(.seed, account: account.accountId) != Self.seedA)
        #expect(store.isReminderDue)
    }

    @Test func setupStopsWhenTheAccountAlreadyHasKeys() async throws {
        let (store, _, _) = try await opened()
        server.keysStatus = 409
        store.startSetup()
        await #expect(throws: IdentityService.Failure.alreadyHasKeys) { try await store.completeSetup(checked: true) }
        #expect(store.readableSeed == nil)
    }

    @Test func restoringNeedsTheWordsForThisAccount() async throws {
        try register(Self.seedA)
        let (store, _, _) = try await opened()
        #expect(store.status == .needsRestore)

        let otherWords = RecoveryWords.words(seed: Self.seedB).joined(separator: " ")
        #expect(await store.importRecoveryWords(otherWords) == .mismatch)
        #expect(await store.importRecoveryWords("abandon abandon") == .problem(.wordCount))
        #expect(await store.importRecoveryWords(Self.wordsA) == .restored)
        #expect(store.status == .ready)
        #expect(store.hasSavedRecoveryWords)
        #expect(!store.isReminderDue)
    }

    @Test func aSeedWithoutKeysOnTheServerRegistersThem() async throws {
        let (store, account, seeds) = try await make()
        try await seeds.store(Self.seedA, account: account)
        await store.open(account)
        await store.initialized()
        #expect(server.signingKey == (try KeyDerivation.keys(seed: Self.seedA)).signingPublicKeyBase64)
        #expect(store.status == .ready)
    }

    @Test func keysRotatedElsewhereReadAsOutOfSync() async throws {
        let (store, account, seeds) = try await make()
        try await seeds.store(Self.seedA, account: account)
        try register(Self.seedB)
        await store.open(account)
        await store.initialized()
        #expect(store.status == .outOfSync)
        #expect(store.readableSeed == Self.seedA)
        #expect(throws: PersonalBlobService.Failure.outOfSync) { try store.writableSeed() }
        #expect(server.signingKey == (try KeyDerivation.keys(seed: Self.seedB)).signingPublicKeyBase64)
    }

    @Test func aChangedWrapSecretRevokesTheSeed() async throws {
        let (store, account, seeds) = try await make()
        try register(Self.seedA)
        try await seeds.store(Self.seedA, account: account)
        server.wrapSecret = Data(repeating: 9, count: 32).base64EncodedString()
        await store.open(account)
        #expect(store.readableSeed == Self.seedA)
        await store.initialized()
        #expect(store.status == .needsRestore)
        #expect(secure.data(.seed, account: account.accountId) == nil)
        #expect(secure.data(.wrapSecret, account: account.accountId) == nil)
    }

    @Test func theSeedOpensOfflineWithTheStoredSecret() async throws {
        let (_, account, seeds) = try await make()
        try await seeds.store(Self.seedA, account: account)
        let offline = SeedStorage(api: ApiClient(timeout: 1), secure: secure, deviceId: { "device-test-1" })
        #expect(offline.load(accountId: account.accountId) == Self.seedA)
        let otherDevice = SeedStorage(api: ApiClient(timeout: 1), secure: secure, deviceId: { "device-test-2" })
        #expect(otherDevice.load(accountId: account.accountId) == nil)
    }

    @Test func unlocksWithAPrefetchedPasskeyOutput() async throws {
        try register(Self.seedA)
        let prf = Data(repeating: 0x80, count: 32)
        let keys = try KeyDerivation.keys(seed: Self.seedA)
        server.slots = [try PasskeyPRF.buildSlot(seed: Self.seedA, prfOutput: prf, userId: FakeIdentityServer.userId, credentialId: "cred-1",
                                                 signingPrivateKey: keys.signingPrivateKey)]
        let (store, _, _) = try await opened()
        try await store.unlockWithPasskey(prefetched: PrfAssertion(credentialId: "cred-1", prfOutput: prf))
        #expect(store.status == .ready)
        #expect(store.readableSeed == Self.seedA)
    }

    @Test func aTamperedSlotIsRefusedAndNothingStored() async throws {
        try register(Self.seedA)
        let prf = Data(repeating: 0x80, count: 32)
        var slot = try PasskeyPRF.buildSlot(seed: Self.seedA, prfOutput: prf, userId: FakeIdentityServer.userId, credentialId: "cred-1",
                                            signingPrivateKey: try KeyDerivation.keys(seed: Self.seedA).signingPrivateKey)
        var signature = Data(base64Encoded: slot.slotSignature)!
        signature[0] ^= 1
        slot.slotSignature = signature.base64EncodedString()
        server.slots = [slot]
        let (store, account, _) = try await opened()
        await #expect(throws: PasskeySlotService.Failure.badSignature) {
            try await store.unlockWithPasskey(prefetched: PrfAssertion(credentialId: "cred-1", prfOutput: prf))
        }
        #expect(store.readableSeed == nil)
        #expect(secure.data(.seed, account: account.accountId) == nil)
    }

    @Test func aPasskeyWithoutASlotOrOutputExplainsWhy() async throws {
        try register(Self.seedA)
        server.slots = [try PasskeyPRF.buildSlot(seed: Self.seedA, prfOutput: Data(repeating: 1, count: 32), userId: FakeIdentityServer.userId,
                                                 credentialId: "cred-1", signingPrivateKey: try KeyDerivation.keys(seed: Self.seedA).signingPrivateKey)]
        let fake = server
        let (api, _) = StubServer.client { fake.reply($0) }
        let service = PasskeySlotService(api: api, identity: IdentityService(api: api))
        await #expect(throws: PasskeySlotService.Failure.noPrfOutput) {
            _ = try await service.unlock(server: api.baseURL, userId: FakeIdentityServer.userId, prefetched: nil) { PrfAssertion(credentialId: "cred-1", prfOutput: nil) }
        }
        await #expect(throws: PasskeySlotService.Failure.noSlotForPasskey) {
            _ = try await service.unlock(server: api.baseURL, userId: FakeIdentityServer.userId, prefetched: nil) { PrfAssertion(credentialId: "cred-2", prfOutput: Data(count: 32)) }
        }
    }

    @Test func personalBlobsRoundTripUnderThePersonalKey() async throws {
        let (store, account, seeds) = try await make()
        try register(Self.seedA)
        try await seeds.store(Self.seedA, account: account)
        await store.open(account)
        await store.initialized()

        #expect(try await store.loadBlob("search-history") == nil)
        try await store.saveBlob("search-history", plaintext: #"{"entries":[{"q":"coffee","at":1700000000000}]}"#)
        let sent = try JSONSerialization.jsonObject(with: server.bodies["PUT /users/me/blobs/search-history"]!) as! [String: Any]
        #expect(sent["nonce"] as? String == "")
        #expect(sent["kmVersion"] as? Int == 3)
        #expect(try await store.loadBlob("search-history")?["entries"]?.arrayValue?.first?["q"] == .string("coffee"))

        server.blobStatus = 409
        await #expect(throws: PersonalBlobService.Failure.outOfSync) {
            try await store.saveBlob("search-history", plaintext: "{}")
        }
    }

    @Test func aBlobThisSeedCantOpenIsUnreadable() async throws {
        let (store, account, seeds) = try await make()
        try register(Self.seedA)
        try await seeds.store(Self.seedA, account: account)
        server.blob = try CryptoEnvelope.sealString("{}", key: KeyDerivation.personalKey(seed: Self.seedB),
                                                    aad: LibraryCrypto.personalBlobAAD(userId: FakeIdentityServer.userId, blobType: "search-history"))
        await store.open(account)
        await #expect(throws: PersonalBlobService.Failure.unreadable("search-history")) { try await store.loadBlob("search-history") }
    }

    @Test func theReminderSnoozesForAHundredAndTwentyDays() async throws {
        try register(Self.seedA)
        let (store, _, _) = try await opened()
        _ = await store.importRecoveryWords(Self.wordsA)
        #expect(!store.isReminderDue)
        store.snoozeReminder()
        #expect(store.recoveryWordsRemindAfter.map { abs($0.timeIntervalSinceNow - IdentityStore.reminderInterval) < 5 } == true)
    }
}

struct PrfStrippingTests {
    @Test func credentialsSentToTheServerCarryNoPrfOutput() throws {
        let credential = WebAuthn.AuthenticationCredential(
            credentialID: Data([1, 2, 3]),
            response: .init(clientDataJSON: "a", authenticatorData: "b", signature: "c", userHandle: "d")
        )
        let json = try JSONValue(data: JSONEncoder().encode(credential))
        #expect(json["clientExtensionResults"] == .object([:]))
        let registration = WebAuthn.RegistrationCredential(credentialID: Data([1]), response: .init(clientDataJSON: "a", attestationObject: "b", transports: []))
        #expect(try JSONValue(data: JSONEncoder().encode(registration))["clientExtensionResults"] == .object([:]))
    }
}
