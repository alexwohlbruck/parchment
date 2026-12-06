import GRDB

/// The device database: public caches per server, all refetchable.
nonisolated enum DeviceSchema {
    static let v1 = [
        "CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)",
        """
        CREATE TABLE server_documents (server TEXT NOT NULL, key TEXT NOT NULL, row TEXT NOT NULL,
          fetched_at INTEGER NOT NULL, schema_version INTEGER NOT NULL, app_version TEXT NOT NULL,
          PRIMARY KEY (server, key))
        """,
    ]

    static var migrator: DatabaseMigrator {
        var migrator = DatabaseMigrator()
        migrator.registerMigration("v1") { db in
            for statement in v1 { try db.execute(sql: statement) }
        }
        return migrator
    }
}
