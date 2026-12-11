import Foundation
import GRDB

/// One account's database, with the small tables every module shares: `meta`, `settings`, `documents`
/// and `list_state`. Entity tables go through `RowTable`.
nonisolated final class AccountDatabase: Sendable {
    let pool: DatabasePool
    private let now: @Sendable () -> Date

    init(pool: DatabasePool, now: @escaping @Sendable () -> Date = Date.init) {
        self.pool = pool
        self.now = now
    }

    static func open(at url: URL) throws -> AccountDatabase {
        AccountDatabase(pool: try AppDatabase.open(at: url, migrator: AccountSchema.migrator))
    }

    /// Fills `meta` the first time; later opens keep the original `created_at`.
    func writeMeta(accountId: String, server: String, userId: String) async throws {
        let createdAt = ISO8601DateFormatter().string(from: now())
        try await pool.write { db in
            for (key, value) in [("account_id", accountId), ("server", server), ("user_id", userId), ("created_at", createdAt)] {
                try db.execute(sql: "INSERT OR IGNORE INTO meta (key, value) VALUES (?, ?)", arguments: [key, value])
            }
        }
    }

    func meta(_ key: String) async throws -> String? {
        try await pool.read { try String.fetchOne($0, sql: "SELECT value FROM meta WHERE key = ?", arguments: [key]) }
    }

    // MARK: settings

    func setting(_ key: String) async throws -> String? {
        try await pool.read { try String.fetchOne($0, sql: "SELECT value FROM settings WHERE key = ?", arguments: [key]) }
    }

    func setSetting(_ key: String, _ value: String?) async throws {
        try await pool.write { db in
            if let value {
                try db.execute(sql: "INSERT OR REPLACE INTO settings (key, value) VALUES (?, ?)", arguments: [key, value])
            } else {
                try db.execute(sql: "DELETE FROM settings WHERE key = ?", arguments: [key])
            }
        }
    }

    // MARK: documents

    /// A single-document cache, decoded as `T`. A row that no longer decodes reads as missing.
    func document<T: Decodable>(_ key: String, as type: T.Type) async throws -> T? {
        let text = try await pool.read { try String.fetchOne($0, sql: "SELECT row FROM documents WHERE key = ?", arguments: [key]) }
        return text.flatMap { try? JSONDecoder().decode(T.self, from: Data($0.utf8)) }
    }

    func setDocument(_ key: String, _ value: some Encodable) async throws {
        let text = String(decoding: try JSONEncoder().encode(value), as: UTF8.self)
        let fetchedAt = now().millisecondsSince1970
        try await pool.write { db in
            try db.execute(sql: "INSERT OR REPLACE INTO documents (key, row, fetched_at) VALUES (?, ?, ?)",
                           arguments: [key, text, fetchedAt])
        }
    }

    func removeDocument(_ key: String) async throws {
        try await pool.write { try $0.execute(sql: "DELETE FROM documents WHERE key = ?", arguments: [key]) }
    }

    // MARK: list_state

    func listFetchedAt(_ list: String) async throws -> Date? {
        let millis = try await pool.read { try Int64.fetchOne($0, sql: "SELECT fetched_at FROM list_state WHERE list = ?", arguments: [list]) }
        return millis.map(Date.init(millisecondsSince1970:))
    }

    func markListFetched(_ list: String) async throws {
        let fetchedAt = now().millisecondsSince1970
        try await pool.write { db in
            try db.execute(sql: "INSERT OR REPLACE INTO list_state (list, fetched_at) VALUES (?, ?)", arguments: [list, fetchedAt])
        }
    }
}

extension Date {
    nonisolated var millisecondsSince1970: Int64 { Int64((timeIntervalSince1970 * 1000).rounded()) }

    nonisolated init(millisecondsSince1970 millis: Int64) {
        self.init(timeIntervalSince1970: Double(millis) / 1000)
    }
}
