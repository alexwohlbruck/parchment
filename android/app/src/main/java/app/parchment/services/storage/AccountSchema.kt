package app.parchment.services.storage

import androidx.room.migration.Migration

/** The account database's SQL, statement for statement as 13a specifies it; iOS runs the same. */
object AccountSchema {
    const val VERSION = 3

    val V1 = listOf(
        "CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)",
        "CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)",
        """CREATE TABLE collections (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, scheme TEXT NOT NULL,
  role TEXT, archived_at TEXT, updated_at TEXT NOT NULL, row TEXT NOT NULL)""",
        "CREATE TABLE bookmarks (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, updated_at TEXT NOT NULL, row TEXT NOT NULL)",
        "CREATE TABLE routes (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, archived_at TEXT, updated_at TEXT NOT NULL, row TEXT NOT NULL)",
        """CREATE TABLE canvases (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, scheme TEXT NOT NULL,
  archived_at TEXT, updated_at TEXT NOT NULL, row TEXT NOT NULL)""",
        "CREATE TABLE user_layers (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, row TEXT NOT NULL)",
        "CREATE TABLE user_layer_groups (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, row TEXT NOT NULL)",
        "CREATE TABLE documents (key TEXT PRIMARY KEY NOT NULL, row TEXT NOT NULL, fetched_at INTEGER NOT NULL)",
        "CREATE TABLE sealed (key TEXT PRIMARY KEY NOT NULL, envelope BLOB NOT NULL, updated_at INTEGER NOT NULL)",
        "CREATE TABLE list_state (list TEXT PRIMARY KEY NOT NULL, fetched_at INTEGER NOT NULL)",
        """CREATE TABLE mutations (seq INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT NOT NULL UNIQUE, type TEXT NOT NULL,
  key TEXT, envelope BLOB NOT NULL, created_at INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL CHECK (status IN ('pending','syncing','failed')), error TEXT)""",
        "CREATE INDEX mutations_key ON mutations(key) WHERE key IS NOT NULL",
        "CREATE TABLE offline_ids (temp_id TEXT PRIMARY KEY NOT NULL, server_id TEXT NOT NULL)",
    )

    /** 18d: points recorded on this phone, vault-sealed, until they reach the user's tracker. */
    val V2 = listOf(
        "CREATE TABLE recording_points (seq INTEGER PRIMARY KEY AUTOINCREMENT, recorded_at INTEGER NOT NULL, point BLOB NOT NULL)",
    )

    /** 20b and 22: friends without their keys, and both directions of invitations, as the server sends them. */
    val V3 = listOf(
        "CREATE TABLE friends (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, handle TEXT NOT NULL, row TEXT NOT NULL)",
        "CREATE INDEX friends_handle ON friends(handle)",
        """CREATE TABLE friend_invitations (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL,
  direction TEXT NOT NULL CHECK (direction IN ('incoming','outgoing')), row TEXT NOT NULL)""",
    )

    /** Hand-written, one per version after 1, never edited once shipped. */
    val MIGRATIONS: Array<Migration> = arrayOf(statements(1, 2, V2), statements(2, 3, V3))

    private fun statements(from: Int, to: Int, sql: List<String>) = object : Migration(from, to) {
        override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) = sql.forEach(db::execSQL)
    }
}

/** The device database: refetchable caches per server, and from version 2 the saved offline areas, so never destructive. */
object DeviceSchema {
    const val VERSION = 2

    val V1 = listOf(
        "CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)",
        """CREATE TABLE server_documents (server TEXT NOT NULL, key TEXT NOT NULL, row TEXT NOT NULL,
  fetched_at INTEGER NOT NULL, schema_version INTEGER NOT NULL, app_version TEXT NOT NULL,
  PRIMARY KEY (server, key))""",
    )

    /** 21b: offline areas, each as its `OfflineRegion` JSON. */
    val V2 = listOf(
        """CREATE TABLE offline_regions (id TEXT PRIMARY KEY NOT NULL, server TEXT NOT NULL,
  created_at TEXT NOT NULL, row TEXT NOT NULL)""",
        "CREATE INDEX offline_regions_server ON offline_regions(server)",
    )

    val MIGRATIONS: Array<Migration> = arrayOf(object : Migration(1, 2) {
        override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) = V2.forEach(db::execSQL)
    })
}
