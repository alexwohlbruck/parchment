import Foundation
import Observation

/// `friend-key-pins.store.ts`: every encrypt-to or verify-from a friend goes through `trustedKeys`, so a key the server
/// swapped in is never used until the user accepts it. The pins sit sealed in the account's database.
@Observable
final class FriendKeyPinsStore: AccountScoped {
    static let shared = FriendKeyPinsStore()
    static let storageKey = "parchment-friend-pins"

    enum Status: Equatable { case pinned, match, mismatch, unavailable, unreadable }

    struct TrustedKeys: Equatable {
        var signingKey: String
        var encryptionKey: String
    }

    private(set) var isStoreUnreadable = false

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var records: [String: (keys: String, status: Status)] = [:]
    @ObservationIgnored private var queue: Task<Void, Never>?
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let now: () -> Date

    init(identity: IdentityStore = .shared, now: @escaping () -> Date = Date.init) {
        self.identity = identity
        self.now = now
    }

    func open(_ account: AccountSession) async {
        self.account = account
    }

    func close() {
        account = nil
        records = [:]
        queue = nil
        isStoreUnreadable = false
    }

    /// The friend's keys, or nil while they're unknown, unreadable or changed.
    func trustedKeys(_ friend: Friendship) async -> TrustedKeys? {
        guard let signingKey = friend.friendSigningKey, let encryptionKey = friend.friendEncryptionKey else {
            return await pinnedKeys(friend.friendHandle)
        }
        let status = await check(friend)
        guard status == .pinned || status == .match else { return nil }
        return TrustedKeys(signingKey: signingKey, encryptionKey: encryptionKey)
    }

    func check(_ friend: Friendship) async -> Status {
        guard let signingKey = friend.friendSigningKey, let encryptionKey = friend.friendEncryptionKey else { return .unavailable }
        let fingerprint = "\(signingKey)|\(encryptionKey)"
        let key = Handle.canonical(friend.friendHandle)
        if let cached = records[key], cached.keys == fingerprint, cached.status != .unavailable, cached.status != .unreadable {
            return cached.status
        }
        return await serial { [self] in
            let status: Status
            do {
                var pins = try await load()
                let decision = KeyPinning.compare(pins[key], signingKey: signingKey, encryptionKey: encryptionKey)
                if decision == .pinned {
                    pins[key] = FriendPin(handle: friend.friendHandle, signingKey: signingKey, encryptionKey: encryptionKey,
                                          firstSeenAt: (now().timeIntervalSince1970 * 1000).rounded())
                    try await save(pins)
                }
                status = Status(decision)
            } catch is KeyPinning.Unreadable {
                isStoreUnreadable = true
                status = .unreadable
            } catch {
                status = .unavailable
            }
            records[key] = (fingerprint, status)
            return status
        }
    }

    /// Re-seals the pins under whichever seed `swap` leaves loaded (`keepPinsAcrossSeedChange`). An unreadable store
    /// stays as it was.
    func keepAcrossSeedChange(_ swap: () async throws -> Void) async throws {
        let pins = (try? await load()) ?? [:]
        try await swap()
        if !pins.isEmpty { try? await save(pins) }
    }

    /// Forgets every pin, for an identity reset.
    func reset() async {
        records = [:]
        isStoreUnreadable = false
        try? await account?.database.setSetting(Self.storageKey, nil)
    }

    private func pinnedKeys(_ handle: String) async -> TrustedKeys? {
        do {
            guard let pin = try await load()[Handle.canonical(handle)] else { return nil }
            return TrustedKeys(signingKey: pin.signingKey, encryptionKey: pin.encryptionKey)
        } catch is KeyPinning.Unreadable {
            isStoreUnreadable = true
            return nil
        } catch {
            return nil
        }
    }

    private struct NoSeed: Error {}

    private func load() async throws -> [String: FriendPin] {
        guard let account else { throw NoSeed() }
        guard let stored = try await account.database.setting(Self.storageKey) else { return [:] }
        guard let seed = identity.readableSeed else { throw NoSeed() }
        return try KeyPinning.open(stored, seed: seed)
    }

    private func save(_ pins: [String: FriendPin]) async throws {
        guard let account, let seed = identity.readableSeed else { throw NoSeed() }
        try await account.database.setSetting(Self.storageKey, try KeyPinning.seal(pins, seed: seed))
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
