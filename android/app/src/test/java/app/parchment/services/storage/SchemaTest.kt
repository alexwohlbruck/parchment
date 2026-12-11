package app.parchment.services.storage

import android.database.sqlite.SQLiteDatabase
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The schema both apps share, column for column, and what happens to databases of other versions. */
@RunWith(RobolectricTestRunner::class)
class SchemaTest {
    /** `PRAGMA table_info` rows as `name type notnull pk`. */
    private val accountTables = mapOf(
        "meta" to listOf("key TEXT 1 1", "value TEXT 1 0"),
        "settings" to listOf("key TEXT 1 1", "value TEXT 1 0"),
        "collections" to listOf("id TEXT 1 1", "position INTEGER 1 0", "scheme TEXT 1 0", "role TEXT 0 0", "archived_at TEXT 0 0", "updated_at TEXT 1 0", "row TEXT 1 0"),
        "bookmarks" to listOf("id TEXT 1 1", "position INTEGER 1 0", "updated_at TEXT 1 0", "row TEXT 1 0"),
        "routes" to listOf("id TEXT 1 1", "position INTEGER 1 0", "archived_at TEXT 0 0", "updated_at TEXT 1 0", "row TEXT 1 0"),
        "canvases" to listOf("id TEXT 1 1", "position INTEGER 1 0", "scheme TEXT 1 0", "archived_at TEXT 0 0", "updated_at TEXT 1 0", "row TEXT 1 0"),
        "user_layers" to listOf("id TEXT 1 1", "position INTEGER 1 0", "row TEXT 1 0"),
        "user_layer_groups" to listOf("id TEXT 1 1", "position INTEGER 1 0", "row TEXT 1 0"),
        "documents" to listOf("key TEXT 1 1", "row TEXT 1 0", "fetched_at INTEGER 1 0"),
        "sealed" to listOf("key TEXT 1 1", "envelope BLOB 1 0", "updated_at INTEGER 1 0"),
        "list_state" to listOf("list TEXT 1 1", "fetched_at INTEGER 1 0"),
        "mutations" to listOf(
            "seq INTEGER 0 1", "id TEXT 1 0", "type TEXT 1 0", "key TEXT 0 0", "envelope BLOB 1 0", "created_at INTEGER 1 0",
            "attempts INTEGER 1 0", "status TEXT 1 0", "error TEXT 0 0",
        ),
        "offline_ids" to listOf("temp_id TEXT 1 1", "server_id TEXT 1 0"),
        "recording_points" to listOf("seq INTEGER 0 1", "recorded_at INTEGER 1 0", "point BLOB 1 0"),
        "friends" to listOf("id TEXT 1 1", "position INTEGER 1 0", "handle TEXT 1 0", "row TEXT 1 0"),
        "friend_invitations" to listOf("id TEXT 1 1", "position INTEGER 1 0", "direction TEXT 1 0", "row TEXT 1 0"),
    )

    private val deviceTables = mapOf(
        "meta" to listOf("key TEXT 1 1", "value TEXT 1 0"),
        "server_documents" to listOf(
            "server TEXT 1 1", "key TEXT 1 2", "row TEXT 1 0", "fetched_at INTEGER 1 0", "schema_version INTEGER 1 0", "app_version TEXT 1 0",
        ),
        "offline_regions" to listOf("id TEXT 1 1", "server TEXT 1 0", "created_at TEXT 1 0", "row TEXT 1 0"),
    )

    @Test
    fun `the account database matches the spec once Room has opened it`() = runBlocking {
        val file = context.getDatabasePath("account-schema.db")
        val database = AccountDatabase.open(context, file)
        database.settings().get("nothing")
        database.close()
        assertEquals(accountTables, tables(file))
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(AccountSchema.VERSION, db.version)
            val index = db.rawQuery("SELECT sql FROM sqlite_master WHERE name = 'mutations_key'", null).use { it.moveToFirst(); it.getString(0) }
            assertEquals("CREATE INDEX mutations_key ON mutations(key) WHERE key IS NOT NULL", index)
            val mutations = db.rawQuery("SELECT sql FROM sqlite_master WHERE name = 'mutations'", null).use { it.moveToFirst(); it.getString(0) }
            assertTrue(mutations.contains("CHECK (status IN ('pending','syncing','failed'))"))
        }
    }

    @Test
    fun `the device database matches the spec`() = runBlocking {
        val database = DeviceDatabase.open(context)
        database.serverDocuments().get("s", "k")
        database.close()
        assertEquals(deviceTables, tables(context.getDatabasePath(DeviceDatabase.FILE_NAME)))
    }

    @Test
    fun `a version 1 device database gains the areas table and keeps its rows`() = runBlocking {
        val file = context.getDatabasePath("device-fixture.db")
        DatabaseFiles.prepare(file, DeviceSchema.V1, latest = 1)
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("INSERT INTO server_documents VALUES ('s', 'k', '{}', 1, 1, '1')")
        }
        val database = DeviceDatabase.open(context, file)
        assertEquals("{}", database.serverDocuments().get("s", "k")?.row)
        assertTrue(database.offlineRegions().all().isEmpty())
        database.close()
        assertEquals(deviceTables, tables(file))
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val index = db.rawQuery("SELECT sql FROM sqlite_master WHERE name = 'offline_regions_server'", null).use { it.moveToFirst(); it.getString(0) }
            assertEquals("CREATE INDEX offline_regions_server ON offline_regions(server)", index)
        }
    }

    @Test
    fun `a version 1 fixture migrates to the latest with its rows`() = runBlocking {
        val file = context.getDatabasePath("account-fixture.db")
        DatabaseFiles.prepare(file, AccountSchema.V1, latest = 1)
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("INSERT INTO settings VALUES ('last-saved-collection-id', 'c1')")
            db.execSQL("INSERT INTO collections VALUES ('c1', 0, 'server-key', 'owner', NULL, '2026-01-01T00:00:00Z', '{\"id\":\"c1\"}')")
            db.execSQL("INSERT INTO mutations (id, type, envelope, created_at, status) VALUES ('m1', 'debug:echo', x'00', 1, 'pending')")
            db.execSQL("INSERT INTO offline_ids VALUES ('offline-1', 's1')")
        }
        val database = AccountDatabase.open(context, file)
        assertEquals("c1", database.settings().get("last-saved-collection-id"))
        assertEquals(listOf("m1"), database.mutations().all().map { it.id })
        assertEquals(mapOf("offline-1" to "s1"), database.offlineIds().all().associate { it.tempId to it.serverId })
        assertEquals("""{"id":"c1"}""", RowTable(database, RowTables.collections).load().single().toString())
        assertEquals(0, database.recordingPoints().count())
        database.close()
        assertEquals(accountTables, tables(file))
    }

    @Test
    fun `a database newer than the build is deleted and opens empty`() = runBlocking {
        val file = context.getDatabasePath("account-newer.db")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE future (x TEXT)")
            db.version = AccountSchema.VERSION + 1
        }
        val database = AccountDatabase.open(context, file)
        assertTrue(database.mutations().all().isEmpty())
        database.close()
        assertFalse("future" in tables(file))
    }

    @Test
    fun `the status check refuses unknown states`() {
        val file = context.getDatabasePath("account-check.db")
        DatabaseFiles.prepare(file, AccountSchema.V1, latest = 1)
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            val inserted = runCatching {
                db.execSQL("INSERT INTO mutations (id, type, envelope, created_at, status) VALUES ('m', 't', x'00', 1, 'done')")
            }
            assertTrue(inserted.isFailure)
        }
    }

    @Test
    fun `the legacy caches are removed and settings kept`() {
        val visibility = stringPreferencesKey("parchment-layer-visibility")
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("parchment-default-templates") to "{}",
            stringPreferencesKey("parchment-default-state") to "[]",
            stringPreferencesKey("configured-integrations") to "[]",
            stringPreferencesKey("parchment-layers-server") to "x",
            stringPreferencesKey("parchment-category-palette") to "{}",
            visibility to "{}",
        )
        removeLegacyCaches(prefs)
        assertEquals(mapOf(Pair(visibility, "{}")), prefs.asMap())
    }

    private fun tables(file: java.io.File): Map<String, List<String>> =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val names = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT IN ('android_metadata', 'room_master_table', 'sqlite_sequence') ORDER BY rowid",
                null,
            ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            names.associateWith { name ->
                db.rawQuery("PRAGMA table_info($name)", null).use { c ->
                    buildList { while (c.moveToNext()) add("${c.getString(1)} ${c.getString(2)} ${c.getInt(3)} ${c.getInt(5)}") }
                }
            }
        }
}
