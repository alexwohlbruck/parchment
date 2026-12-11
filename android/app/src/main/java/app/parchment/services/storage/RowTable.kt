package app.parchment.services.storage

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import app.parchment.lib.sync.isOfflineId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** An indexed column: a copy of the row's [field], kept for sorting and filtering. */
data class IndexedColumn(val column: String, val field: String, val nullable: Boolean = true)

/** One entity table: `id`, `position`, the [columns] and `row`, the server's JSON as received. */
data class RowTableSpec(val name: String, val columns: List<IndexedColumn> = emptyList())

object RowTables {
    val collections = RowTableSpec(
        "collections",
        listOf(
            IndexedColumn("scheme", "scheme", nullable = false),
            IndexedColumn("role", "role"),
            IndexedColumn("archived_at", "archivedAt"),
            IndexedColumn("updated_at", "updatedAt", nullable = false),
        ),
    )
    val bookmarks = RowTableSpec("bookmarks", listOf(IndexedColumn("updated_at", "updatedAt", nullable = false)))
    val routes = RowTableSpec(
        "routes",
        listOf(IndexedColumn("archived_at", "archivedAt"), IndexedColumn("updated_at", "updatedAt", nullable = false)),
    )
    val canvases = RowTableSpec(
        "canvases",
        listOf(
            IndexedColumn("scheme", "scheme", nullable = false),
            IndexedColumn("archived_at", "archivedAt"),
            IndexedColumn("updated_at", "updatedAt", nullable = false),
        ),
    )
    val userLayers = RowTableSpec("user_layers")
    val userLayerGroups = RowTableSpec("user_layer_groups")
}

/**
 * The generic helper behind every entity repository, so none of them hand-writes these again.
 * Rows load in `position` order: the last server list's order, with offline rows (negative
 * positions) first.
 */
class RowTable(private val db: RoomDatabase, private val spec: RowTableSpec) {
    private val columnNames = listOf("id", "position") + spec.columns.map { it.column } + "row"
    private val insertSql =
        "INSERT OR REPLACE INTO ${spec.name} (${columnNames.joinToString()}) VALUES (${columnNames.joinToString { "?" }})"

    suspend fun load(): List<JsonObject> = db.withTransaction {
        writable().query("SELECT row FROM ${spec.name} ORDER BY position, rowid").use { cursor ->
            buildList { while (cursor.moveToNext()) parse(cursor.getString(0))?.let(::add) }
        }
    }

    /** One transaction: the server's list in its order, keeping offline rows it doesn't have yet in front. */
    suspend fun replaceAll(rows: List<JsonObject>) = db.withTransaction {
        val sql = writable()
        val incoming = rows.mapNotNullTo(HashSet()) { it.id }
        val kept = offlineIds(sql).filter { it !in incoming }
        sql.execSQL(
            "DELETE FROM ${spec.name} WHERE id NOT IN (${kept.joinToString { "?" }})",
            kept.toTypedArray(),
        )
        kept.forEachIndexed { index, id ->
            sql.execSQL("UPDATE ${spec.name} SET position = ? WHERE id = ?", arrayOf<Any>(index - kept.size.toLong(), id))
        }
        rows.forEachIndexed { index, row -> insert(sql, row, index.toLong()) }
    }

    /** Keeps the row's position, or puts a new row after the rest (an offline row before them). */
    suspend fun upsert(row: JsonObject) = db.withTransaction {
        val id = row.id ?: return@withTransaction
        val sql = writable()
        insert(sql, row, position(sql, id) ?: if (isOfflineId(id)) front(sql) else back(sql))
    }

    suspend fun remove(id: String) = db.withTransaction {
        writable().execSQL("DELETE FROM ${spec.name} WHERE id = ?", arrayOf(id))
    }

    /** The server's row where the offline one was, dropping a copy a replayed create already added. */
    suspend fun replaceOffline(oldId: String, row: JsonObject) = db.withTransaction {
        val id = row.id ?: return@withTransaction
        val sql = writable()
        val position = position(sql, oldId) ?: front(sql)
        sql.execSQL("DELETE FROM ${spec.name} WHERE id IN (?, ?)", arrayOf(oldId, id))
        insert(sql, row, position)
    }

    private fun writable(): SupportSQLiteDatabase = db.openHelper.writableDatabase

    private fun insert(sql: SupportSQLiteDatabase, row: JsonObject, position: Long) {
        val id = row.id ?: return
        val indexed = spec.columns.map { column -> row.text(column.field) ?: if (column.nullable) null else "" }
        sql.execSQL(insertSql, (listOf<Any?>(id, position) + indexed + row.toString()).toTypedArray())
    }

    private fun position(sql: SupportSQLiteDatabase, id: String): Long? =
        sql.query("SELECT position FROM ${spec.name} WHERE id = ?", arrayOf(id)).use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun front(sql: SupportSQLiteDatabase): Long = minOf(scalar(sql, "MIN(position)") ?: 0, 0) - 1

    private fun back(sql: SupportSQLiteDatabase): Long = (scalar(sql, "MAX(position)") ?: -1) + 1

    private fun scalar(sql: SupportSQLiteDatabase, expression: String): Long? =
        sql.query("SELECT $expression FROM ${spec.name}").use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }

    private fun offlineIds(sql: SupportSQLiteDatabase): List<String> =
        sql.query("SELECT id FROM ${spec.name} ORDER BY position, rowid").use { cursor ->
            buildList { while (cursor.moveToNext()) cursor.getString(0).takeIf(::isOfflineId)?.let(::add) }
        }

    private fun parse(text: String): JsonObject? = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (_: SerializationException) {
        null
    }

    private val JsonObject.id: String? get() = text("id")

    private fun JsonObject.text(field: String): String? = (this[field] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
