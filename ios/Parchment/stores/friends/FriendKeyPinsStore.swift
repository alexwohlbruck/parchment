import Foundation
import Observation
import ParchmentKit

/// `friend-key-pins.store.ts`: every encrypt-to or verify-from a friend goes through `trustedKeys`, so a key the server
/// swapped in is never used until the user accepts it. The pins sit sealed in the account's `friends:pins` document.
@Observable
final class FriendKeyPinsStore: AccountScoped {
    static let shared = FriendKeyPinsStore()
    static let documentKey = "friends:pins"
    /// Where 13g kept them before 22 named the document.
    private static let legacySettingKey = "parchment-friend-pins"

    enum Status: Equatable { case pinned, match, mismatch, unavailable, unreadable }

    struct TrustedKeys: Equatable {
        var signingKey: String
        var encryptionKey: String
    }

    struct Record: Equatable {
        var keys: String
        var status: Status
        var verified: Bool
    }

    private(set) var isStoreUnreadable = false
    private(set) var records: [String: Record] = [:]

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var queue: Task<Void, Never>?
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let now: () -> Date

    init(identity: IdentityStore = .shared, now: @escaping () -> Date = Date.init) {
        self.identity = identity
        self.now = now
    }

    func open(_ account: AccountSession) async {
        self.account = account
        #if DEBUG
        if LaunchOptions.friendsFixture { installFixture() }
        #endif
    }

    #if DEBUG
    func installFixture() {
        records = Dictionary(uniqueKeysWithValues: FriendsFixture.friends.compactMap { friend in
            friend.keysFingerprint.map { (Handle.canonical(friend.friendHandle), Record(keys: $0, status: friend.id == "f2" ? .mismatch : .match, verified: friend.id == "f1")) }
        })
    }
    #endif

    func close() {
        account = nil
        records = [:]
        queue = nil
        isStoreUnreadable = false
        #if DEBUG
        if LaunchOptions.friendsFixture { installFixture() }
        #endif
    }

    func record(for handle: String) -> Record? {
        records[Handle.canonical(handle)]
    }

    /// The friend's keys, or nil while they're unknown, unreadable or changed. A friend from the offline cache has no
    /// keys on its row, so its pinned keys stand in.
    func trustedKeys(_ friend: Friendship) async -> TrustedKeys? {
        guard let signingKey = friend.friendSigningKey, let encryptionKey = friend.friendEncryptionKey else {
            return await pinnedKeys(friend.friendHandle)
        }
        let status = await check(friend)
        guard status == .pinned || status == .match else { return nil }
        return TrustedKeys(signingKey: signingKey, encryptionKey: encryptionKey)
    }

    func check(_ friend: Friendship) async -> Status {
        guard let fingerprint = friend.keysFingerprint, let signingKey = friend.friendSigningKey,
              let encryptionKey = friend.friendEncryptionKey
        else { return .unavailable }
        let key = Handle.canonical(friend.friendHandle)
        if let cached = records[key], cached.keys == fingerprint, cached.status != .unavailable, cached.status != .unreadable {
            return cached.status
        }
        return await serial { [self] in
            var record = Record(keys: fingerprint, status: .unavailable, verified: false)
            do {
                var pins = try await load()
                let decision = KeyPinning.compare(pins[key], signingKey: signingKey, encryptionKey: encryptionKey)
                if decision == .pinned {
                    pins[key] = FriendPin(handle: friend.friendHandle, signingKey: signingKey, encryptionKey: encryptionKey,
                                          firstSeenAt: nowMs())
                    try await save(pins)
                }
                record.status = Status(decision)
                record.verified = pins[key]?.verified ?? false
            } catch {
                record.status = noteFailure(error)
            }
            records[key] = record
            return record.status
        }
    }

    func checkAll(_ friends: [Friendship]) async {
        for friend in friends { _ = await check(friend) }
    }

    /// "Numbers match": the friend's current keys replace the pin, verified.
    func acceptKeys(_ friend: Friendship) async throws {
        guard let fingerprint = friend.keysFingerprint, let signingKey = friend.friendSigningKey,
              let encryptionKey = friend.friendEncryptionKey
        else { return }
        try await serialThrowing { [self] in
            var pins = try await load()
            pins[Handle.canonical(friend.friendHandle)] = FriendPin(handle: friend.friendHandle, signingKey: signingKey,
                                                                    encryptionKey: encryptionKey, firstSeenAt: nowMs(), verified: true)
            try await save(pins)
            records[Handle.canonical(friend.friendHandle)] = Record(keys: fingerprint, status: .match, verified: true)
        }
    }

    func markVerified(_ friend: Friendship) async throws {
        try await serialThrowing { [self] in
            let key = Handle.canonical(friend.friendHandle)
            var pins = try await load()
            guard pins[key] != nil else { return }
            pins[key]?.verified = true
            try await save(pins)
            records[key]?.verified = true
        }
    }

    /// After this user removed the friend, so adding them back starts fresh.
    func forget(_ handle: String) async {
        try? await serialThrowing { [self] in
            let key = Handle.canonical(handle)
            records[key] = nil
            do {
                var pins = try await load()
                guard pins.removeValue(forKey: key) != nil else { return }
                try await save(pins)
            } catch {
                _ = noteFailure(error)
            }
        }
    }

    /// Retry: read the store again and check every friend.
    func recheck(_ friends: [Friendship]) async {
        records = [:]
        isStoreUnreadable = false
        await checkAll(friends)
    }

    /// Start over: forget the sealed blob, then pin everyone's current keys.
    func resetAll(_ friends: [Friendship]) async {
        await reset()
        await checkAll(friends)
    }

    /// Re-seals the pins under whichever seed `swap` leaves loaded (`keepPinsAcrossSeedChange`). An unreadable store
    /// stays as it was.
    func keepAcrossSeedChange(_ swap: () async throws -> Void) async throws {
        let pins = (try? await load()) ?? [:]
        try await swap()
        if !pins.isEmpty { try? await save(pins) }
    }

    /// Forgets every pin, for an identity reset or Start over.
    func reset() async {
        records = [:]
        isStoreUnreadable = false
        try? await account?.database.removeDocument(Self.documentKey)
        try? await account?.database.setSetting(Self.legacySettingKey, nil)
    }

    private func pinnedKeys(_ handle: String) async -> TrustedKeys? {
        do {
            guard let pin = try await load()[Handle.canonical(handle)] else { return nil }
            return TrustedKeys(signingKey: pin.signingKey, encryptionKey: pin.encryptionKey)
        } catch {
            _ = noteFailure(error)
            return nil
        }
    }

    private func noteFailure(_ error: Error) -> Status {
        guard error is KeyPinning.Unreadable else { return .unavailable }
        isStoreUnreadable = true
        return .unreadable
    }

    private func nowMs() -> Double { (now().timeIntervalSince1970 * 1000).rounded() }

    private struct NoSeed: Error {}

    private func load() async throws -> [String: FriendPin] {
        guard let account else { throw NoSeed() }
        let stored: String
        if let document = try await account.database.document(Self.documentKey, as: JSONValue.self) {
            stored = JSONText.string(document)
        } else if let legacy = try await account.database.setting(Self.legacySettingKey) {
            stored = legacy
        } else {
            return [:]
        }
        guard let seed = identity.readableSeed else { throw NoSeed() }
        return try KeyPinning.open(stored, seed: seed)
    }

    private func save(_ pins: [String: FriendPin]) async throws {
        guard let account, let seed = identity.readableSeed else { throw NoSeed() }
        let sealed = try JSONValue(text: KeyPinning.seal(pins, seed: seed))
        try await account.database.setDocument(Self.documentKey, sealed)
        try await account.database.setSetting(Self.legacySettingKey, nil)
    }

    /// The pins are one sealed value, so read-modify-write must not interleave.
    private func serial(_ work: @escaping () async -> Status) async -> Status {
        let previous = queue
        let task = Task { () -> Status in
            await previous?.value
            return await work()
        }
        queue = Task { _ = await task.value }
        return await task.value
    }

    private func serialThrowing(_ work: @escaping () async throws -> Void) async throws {
        let previous = queue
        let task = Task { () -> Result<Void, Error> in
            await previous?.value
            do { return .success(try await work()) } catch { return .failure(error) }
        }
        queue = Task { _ = await task.value }
        try await task.value.get()
    }
}

private extension FriendKeyPinsStore.Status {
    init(_ decision: KeyPinning.Decision) {
        switch decision {
        case .pinned: self = .pinned
        case .match: self = .match
        case .mismatch: self = .mismatch
        }
    }
}
