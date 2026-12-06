import Foundation
import GRDB

/// Port of `useAppDataCache`: public documents per server in the device database. A stale entry still
/// paints; the caller just refetches it.
nonisolated final class ServerDocumentCache: Sendable {
    static let shared = ServerDocumentCache()

    nonisolated struct Entry<Value: Sendable>: Sendable {
        var value: Value
        var isStale: Bool
    }

    static let defaultMaxAge: TimeInterval = 24 * 60 * 60

    private let pool: DatabasePool?
    private let appVersion: String
    private let now: @Sendable () -> Date

    init(paths: StoragePaths = .standard, appVersion: String = AppInfo.version, now: @escaping @Sendable () -> Date = Date.init) {
        self.appVersion = appVersion
        self.now = now
        pool = Self.openPool(at: paths.device)
    }

    /// All caches: a database that won't open is deleted and made again.
    private static func openPool(at url: URL) -> DatabasePool? {
        if let pool = try? AppDatabase.open(at: url, migrator: DeviceSchema.migrator) { return pool }
        AppDatabase.delete(at: url)
        return try? AppDatabase.open(at: url, migrator: DeviceSchema.migrator)
    }

    /// `maxAge` nil means never stale by age, for documents refetched at every launch anyway.
    func read<Value: Decodable & Sendable>(_ type: Value.Type, server: URL, key: String, schemaVersion: Int = 1,
                                           maxAge: TimeInterval? = ServerDocumentCache.defaultMaxAge) async -> Entry<Value>? {
        guard let pool else { return nil }
        let server = AccountId.normalize(server.absoluteString)
        let stored = try? await pool.read { db in
            try Row.fetchOne(db, sql: "SELECT * FROM server_documents WHERE server = ? AND key = ?", arguments: [server, key]).map {
                (row: $0["row"] as String, fetchedAt: $0["fetched_at"] as Int64, schemaVersion: $0["schema_version"] as Int,
                 appVersion: $0["app_version"] as String)
            }
        }
        guard let stored, let value = try? JSONDecoder().decode(Value.self, from: Data(stored.row.utf8)) else { return nil }
        let fetchedAt = Date(millisecondsSince1970: stored.fetchedAt)
        let stale = stored.schemaVersion != schemaVersion
            || stored.appVersion != appVersion
            || maxAge.map { now().timeIntervalSince(fetchedAt) > $0 } ?? false
        return Entry(value: value, isStale: stale)
    }

    func write(_ value: some Encodable, server: URL, key: String, schemaVersion: Int = 1) async {
        guard let pool, let data = try? JSONEncoder().encode(value) else { return }
        let arguments: StatementArguments = [AccountId.normalize(server.absoluteString), key, String(decoding: data, as: UTF8.self),
                                             now().millisecondsSince1970, schemaVersion, appVersion]
        do {
            try await pool.write { db in
                try db.execute(sql: """
                    INSERT OR REPLACE INTO server_documents (server, key, row, fetched_at, schema_version, app_version)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, arguments: arguments)
            }
        } catch {
            AppDatabase.log.error("server document \(key, privacy: .public) not cached: \(error.localizedDescription, privacy: .public)")
        }
    }
}
