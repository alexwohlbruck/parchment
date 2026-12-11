import Foundation
import Observation
import ParchmentKit
import UIKit

/// `rotateMasterKey` with `identity.store.ts`'s `rotateKeys` and `requestRotateKeys`: a new seed, every record re-sealed
/// to it, one passkey tap per slot, the new words, then one atomic commit. Nothing reaches the server before the commit.
@Observable
final class KeyRotationStore {
    static let shared = KeyRotationStore()

    struct SlotFailure: Identifiable, Equatable {
        var credentialId: String
        var reason: String
        var id: String { credentialId }
    }

    enum Step: Equatable {
        case before
        case running(String)
        case words([String])
        case done([SlotFailure])
        case failed(String)
    }

    var isPresented = false
    private(set) var step = Step.before

    @ObservationIgnored private var wordsAnswer: CheckedContinuation<Bool?, Never>?
    @ObservationIgnored private let service: KeyRotationService
    @ObservationIgnored private let slots: PasskeySlotService
    @ObservationIgnored private let collectionsService: CollectionsService
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let friends: FriendsStore
    @ObservationIgnored private let pins: FriendKeyPinsStore

    init(service: KeyRotationService = KeyRotationService(), slots: PasskeySlotService = PasskeySlotService(),
         collectionsService: CollectionsService = CollectionsService(), scope: AccountScope = .shared, identity: IdentityStore = .shared,
         friends: FriendsStore = .shared, pins: FriendKeyPinsStore = .shared) {
        self.service = service
        self.slots = slots
        self.collectionsService = collectionsService
        self.scope = scope
        self.identity = identity
        self.friends = friends
        self.pins = pins
    }

    var isRunning: Bool {
        switch step {
        case .running, .words: true
        case .before, .done, .failed: false
        }
    }

    /// `requestRotateKeys`: opens the sheet on its first step.
    func request() {
        guard !isRunning else { return }
        step = .before
        isPresented = true
    }

    func start() {
        guard !isRunning else { return }
        step = .running(String(localized: "friends.rotateKeys.progress.starting"))
        UIApplication.shared.isIdleTimerDisabled = true
        Task {
            defer { UIApplication.shared.isIdleTimerDisabled = false }
            do {
                step = .done(try await rotate())
            } catch {
                step = .failed((error as? LocalizedError)?.errorDescription ?? String(localized: "friends.rotateKeys.failedFallback"))
            }
        }
    }

    /// The words step's answer: nil backs out, and nothing changes.
    func answerWords(checked: Bool?) {
        wordsAnswer?.resume(returning: checked)
        wordsAnswer = nil
    }

    private func progress(_ key: String, _ args: [String: Any] = [:]) {
        step = .running(t("friends.rotateKeys.progress.\(key)", args))
    }

    // MARK: the rotation

    private func rotate() async throws -> [SlotFailure] {
        guard let account = scope.current, identity.status == .ready, let oldKeys = identity.keys else {
            throw KeyRotation.Failure.server(String(localized: "friends.rotateKeys.errors.staleKeys"))
        }
        let server = account.server
        let oldSeed = try identity.writableSeed()
        let newSeed = KeyDerivation.generateSeed()
        let newKeys = try KeyDerivation.keys(seed: newSeed)
        let seeds = KeyRotation.Seeds(old: oldSeed, new: newSeed, userId: account.userId)
        let expectedCurrent = try await service.kmVersion(server: server)

        progress("listing")
        let blobTypes = try await service.blobTypes(server: server)
        var blobs: [JSONValue] = []
        for (index, type) in blobTypes.enumerated() {
            progress("reencryptBlob", ["type": type, "index": index + 1, "total": blobTypes.count])
            guard let envelope = try await service.blob(type, server: server) else { continue }
            blobs.append(try KeyRotation.blob(envelope, type: type, seeds: seeds))
        }

        let collectionRows = try await service.rows("library/collections", server: server).compactMap(Collection.init)
        var collections: [JSONValue] = []
        for (index, collection) in collectionRows.enumerated() where collection.metadataEncrypted != nil || collection.isPrivate {
            progress("reencryptCollection", ["index": index + 1, "total": collectionRows.count])
            let points: [CollectionRekey.EncryptedPoint] = collection.isPrivate
                ? try await collectionsService.encryptedPointRows(collection.id, server: server).map { .init(id: $0.id, encryptedData: $0.encryptedData) }
                : []
            if let rebuilt = try KeyRotation.collection(id: collection.id, scheme: collection.scheme, metadataEncrypted: collection.metadataEncrypted,
                                                        version: collection.metadataKeyVersion, points: points, seeds: seeds) {
                collections.append(rebuilt)
            }
        }

        let routes = try await records("library/routes", .route, seeds: seeds, server: server)
        let canvases = try await records("library/canvases", .canvas, seeds: seeds, server: server)
        let trips = try await records("library/trips", .trip, seeds: seeds, server: server)

        let friendKeys = await trustedFriendKeys()
        let privateVersions = Dictionary(collectionRows.filter(\.isPrivate).map { ($0.id, $0.metadataKeyVersion) }) { first, _ in first }
        let shares = privateVersions.isEmpty ? [] : try KeyRotation.outgoingShares(
            try await service.outgoingShares(server: server), privateVersions: privateVersions, newSeed: newSeed,
            newPrivateKey: newKeys.encryptionPrivateKey, recipientKeys: friendKeys)
        let incomingShares = KeyRotation.incomingShares(try await service.incomingShares(server: server), oldPrivateKey: oldKeys.encryptionPrivateKey,
                                                        newPrivateKey: newKeys.encryptionPrivateKey, senderKeys: friendKeys)

        let existingSlots = try await slots.slots(server: server)
        var newSlots: [JSONValue] = []
        var failures: [SlotFailure] = []
        for (index, slot) in existingSlots.enumerated() {
            progress("resealingSlot", ["index": index + 1, "total": existingSlots.count])
            guard let prfOutput = try? await identity.assertPrf(credentialId: slot.credentialId) else {
                failures.append(SlotFailure(credentialId: slot.credentialId, reason: "no-prf"))
                continue
            }
            guard let sealed = try? PasskeyPRF.buildSlot(seed: newSeed, prfOutput: prfOutput, userId: account.userId,
                                                         credentialId: slot.credentialId, signingPrivateKey: newKeys.signingPrivateKey),
                  let json = try? JSONValue.encoding(sealed)
            else {
                failures.append(SlotFailure(credentialId: slot.credentialId, reason: "sign-failed"))
                continue
            }
            newSlots.append(json)
        }

        progress("confirmingRecoveryWords")
        let checked = await withCheckedContinuation { continuation in
            wordsAnswer = continuation
            step = .words(RecoveryWords.words(seed: newSeed))
        }
        guard let checked else { throw KeyRotation.Failure.cancelled }

        progress("committing")
        _ = try await service.commit(.object([
            "expectedCurrent": .number(Double(expectedCurrent)),
            "signingKey": .string(newKeys.signingPublicKeyBase64), "encryptionKey": .string(newKeys.encryptionPublicKeyBase64),
            "blobs": .array(blobs), "collections": .array(collections), "routes": .array(routes), "canvases": .array(canvases),
            "trips": .array(trips), "shares": .array(shares), "incomingShares": .array(incomingShares), "slots": .array(newSlots),
            "recoveryKeyConfirmed": .bool(true),
        ]), server: server)

        progress("storingSeed")
        do {
            try await pins.keepAcrossSeedChange { try await identity.adoptSeed(newSeed) }
        } catch {
            await identity.checkAgainstServer()
            throw error
        }
        if checked { identity.markRecoveryWordsSaved() }
        return failures
    }

    private func records(_ path: String, _ kind: KeyRotation.SealedKind, seeds: KeyRotation.Seeds, server: URL) async throws -> [JSONValue] {
        try await service.rows(path, server: server).compactMap { row in
            guard let id = row["id"]?.stringValue else { return nil }
            return try KeyRotation.record(kind, id: id, metadataEncrypted: row["metadataEncrypted"]?.stringValue,
                                          bodyEncrypted: row["bodyEncrypted"]?.stringValue, seeds: seeds)
        }
    }

    /// Every friend's pinned encryption key, by canonical handle.
    private func trustedFriendKeys() async -> [String: Data] {
        await friends.load()
        var keys: [String: Data] = [:]
        for friend in friends.friends {
            if let trusted = await pins.trustedKeys(friend), let key = Data(base64Encoded: trusted.encryptionKey) {
                keys[Handle.canonical(friend.friendHandle)] = key
            }
        }
        return keys
    }
}
