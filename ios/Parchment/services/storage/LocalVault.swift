import Foundation
import ParchmentKit
import GRDB
import OSLog

/// Seals anything decrypted that has to reach the disk, under a random key per account kept in the secure
/// store. Deleting the key at sign-out makes every sealed row unreadable at once.
nonisolated final class LocalVault: Sendable {
    static let keyContext = "parchment-local-vault-v1"
    static let recordType = "local-vault"

    let accountId: String
    private let key: Data
    private let random: RandomSource

    init(accountId: String, key: Data, random: RandomSource = SystemRandom()) {
        self.accountId = accountId
        self.key = key
        self.random = random
    }

    /// The account's vault, making its key the first time the account opens.
    static func open(accountId: String, secure: SecureStore, random: RandomSource = SystemRandom()) -> LocalVault {
        if let key = secure.data(.vault, account: accountId), key.count == 32 {
            return LocalVault(accountId: accountId, key: key, random: random)
        }
        let key = random.bytes(32)
        secure.set(key, .vault, account: accountId)
        return LocalVault(accountId: accountId, key: key, random: random)
    }

    static func deleteKey(accountId: String, secure: SecureStore) {
        secure.set(nil, .vault, account: accountId)
    }

    /// `recordId` is `<table>:<key>`, so a value copied to another row or table won't open.
    func seal(_ plaintext: Data, recordId: String) throws -> Data {
        try CryptoEnvelope.seal(plaintext, key: key, aad: aad(recordId), random: random)
    }

    func open(_ envelope: Data, recordId: String) throws -> Data {
        try CryptoEnvelope.open(envelope, key: key, aad: aad(recordId))
    }

    private func aad(_ recordId: String) -> AAD {
        AAD(userId: accountId, recordType: Self.recordType, recordId: recordId, keyContext: Self.keyContext)
    }
}

/// The `sealed` table: vault-sealed values such as the recents mirrors (`blob:recent-places`).
nonisolated struct SealedValues: Sendable {
    let database: AccountDatabase
    let vault: LocalVault

    /// A value that won't open is deleted and reads as missing; the next fetch rebuilds it.
    func load(_ key: String) async throws -> Data? {
        let envelope = try await database.pool.read { try Data.fetchOne($0, sql: "SELECT envelope FROM sealed WHERE key = ?", arguments: [key]) }
        guard let envelope else { return nil }
        do {
            return try vault.open(envelope, recordId: "sealed:\(key)")
        } catch {
            AppDatabase.log.error("sealed \(key, privacy: .public) won't open; deleting it")
            try await remove(key)
            return nil
        }
    }

    func save(_ key: String, _ plaintext: Data) async throws {
        let envelope = try vault.seal(plaintext, recordId: "sealed:\(key)")
        let updatedAt = Date.now.millisecondsSince1970
        try await database.pool.write { db in
            try db.execute(sql: "INSERT OR REPLACE INTO sealed (key, envelope, updated_at) VALUES (?, ?, ?)",
                           arguments: [key, envelope, updatedAt])
        }
    }

    func remove(_ key: String) async throws {
        try await database.pool.write { try $0.execute(sql: "DELETE FROM sealed WHERE key = ?", arguments: [key]) }
    }
}
