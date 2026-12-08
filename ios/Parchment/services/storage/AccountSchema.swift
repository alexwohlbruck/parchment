import GRDB

/// The account database's schema. The SQL is normative and shared with Android's Room migrations:
/// never edit a shipped migration, add the next one.
nonisolated enum AccountSchema {
    static let v1 = [
        "CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)",
        "CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)",
        """
        CREATE TABLE collections (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, scheme TEXT NOT NULL,
          role TEXT, archived_at TEXT, updated_at TEXT NOT NULL, row TEXT NOT NULL)
        """,
        "CREATE TABLE bookmarks (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, updated_at TEXT NOT NULL, row TEXT NOT NULL)",
        """
        CREATE TABLE routes (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, archived_at TEXT, updated_at TEXT NOT NULL,
          row TEXT NOT NULL)
        """,
        """
        CREATE TABLE canvases (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, scheme TEXT NOT NULL,
          archived_at TEXT, updated_at TEXT NOT NULL, row TEXT NOT NULL)
        """,
        "CREATE TABLE user_layers (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, row TEXT NOT NULL)",
        "CREATE TABLE user_layer_groups (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, row TEXT NOT NULL)",
        "CREATE TABLE documents (key TEXT PRIMARY KEY NOT NULL, row TEXT NOT NULL, fetched_at INTEGER NOT NULL)",
        "CREATE TABLE sealed (key TEXT PRIMARY KEY NOT NULL, envelope BLOB NOT NULL, updated_at INTEGER NOT NULL)",
        "CREATE TABLE list_state (list TEXT PRIMARY KEY NOT NULL, fetched_at INTEGER NOT NULL)",
        """
        CREATE TABLE mutations (seq INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT NOT NULL UNIQUE, type TEXT NOT NULL,
          key TEXT, envelope BLOB NOT NULL, created_at INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
          status TEXT NOT NULL CHECK (status IN ('pending','syncing','failed')), error TEXT)
        """,
        "CREATE INDEX mutations_key ON mutations(key) WHERE key IS NOT NULL",
        "CREATE TABLE offline_ids (temp_id TEXT PRIMARY KEY NOT NULL, server_id TEXT NOT NULL)",
    ]

    /// 18d: points recorded on this phone, vault-sealed, until they reach the user's tracker.
    static let v2 = [
        "CREATE TABLE recording_points (seq INTEGER PRIMARY KEY AUTOINCREMENT, recorded_at INTEGER NOT NULL, point BLOB NOT NULL)",
    ]

    /// 20b and 22: friends without their keys, and both directions of invitations, as the server sends them.
    static let v3 = [
        "CREATE TABLE friends (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, handle TEXT NOT NULL, row TEXT NOT NULL)",
        "CREATE INDEX friends_handle ON friends(handle)",
        """
        CREATE TABLE friend_invitations (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL,
          direction TEXT NOT NULL CHECK (direction IN ('incoming','outgoing')), row TEXT NOT NULL)
        """,
    ]

    static var migrator: DatabaseMigrator {
        var migrator = DatabaseMigrator()
        migrator.registerMigration("v1") { db in
            for statement in v1 { try db.execute(sql: statement) }
        }
        migrator.registerMigration("v2") { db in
            for statement in v2 { try db.execute(sql: statement) }
        }
        migrator.registerMigration("v3") { db in
            for statement in v3 { try db.execute(sql: statement) }
        }
        return migrator
    }
}
