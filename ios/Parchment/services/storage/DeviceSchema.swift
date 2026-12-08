import Foundation
import GRDB

/// The device database: public caches per server, and from v2 the saved offline areas, which are never dropped.
nonisolated enum DeviceSchema {
    static let v1 = [
        "CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)",
        """
        CREATE TABLE server_documents (server TEXT NOT NULL, key TEXT NOT NULL, row TEXT NOT NULL,
          fetched_at INTEGER NOT NULL, schema_version INTEGER NOT NULL, app_version TEXT NOT NULL,
          PRIMARY KEY (server, key))
        """,
    ]

    static let v2 = [
        "CREATE TABLE offline_regions (id TEXT PRIMARY KEY NOT NULL, server TEXT NOT NULL, created_at TEXT NOT NULL, row TEXT NOT NULL)",
        "CREATE INDEX offline_regions_server ON offline_regions(server)",
    ]

    /// One pool per process, shared by the caches and the offline areas.
    static let shared: DatabasePool? = open(at: StoragePaths.standard.device)

    /// A database that won't open is deleted and made again.
    static func open(at url: URL) -> DatabasePool? {
        if let pool = try? AppDatabase.open(at: url, migrator: migrator) { return pool }
        AppDatabase.delete(at: url)
        return try? AppDatabase.open(at: url, migrator: migrator)
    }

    static var migrator: DatabaseMigrator {
        var migrator = DatabaseMigrator()
        migrator.registerMigration("v1") { db in
            for statement in v1 { try db.execute(sql: statement) }
        }
        migrator.registerMigration("v2") { db in
            for statement in v2 { try db.execute(sql: statement) }
        }
        return migrator
    }
}
