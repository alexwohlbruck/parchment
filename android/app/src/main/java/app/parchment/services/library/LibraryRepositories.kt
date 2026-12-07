package app.parchment.services.library

import app.parchment.lib.library.persistableCollection
import app.parchment.lib.library.persistableCanvas
import app.parchment.lib.library.persistableRoute
import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.ListStateEntry
import app.parchment.services.storage.RowTable
import app.parchment.services.storage.RowTableSpec
import app.parchment.services.storage.RowTables
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.SavedCanvas
import app.parchment.types.SavedRoute
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** One entity's table, typed: rows decode leniently and a row that won't is skipped. */
open class TypedRowRepository<T>(
    private val session: AccountSession,
    private val spec: RowTableSpec,
    private val serializer: KSerializer<T>,
    private val toRow: (T) -> T = { it },
) {
    private val table: RowTable = session.table(spec)

    suspend fun load(): List<T> = table.load().mapNotNull { runCatching { json.decodeFromJsonElement(serializer, it) }.getOrNull() }

    suspend fun replaceAll(rows: List<T>) {
        table.replaceAll(rows.map(::encode))
        session.database.listState().put(ListStateEntry(spec.name, System.currentTimeMillis()))
    }

    suspend fun upsert(row: T) = table.upsert(encode(row))

    suspend fun remove(id: String) = table.remove(id)

    private fun encode(row: T) = json.encodeToJsonElement(serializer, toRow(row)).jsonObject

    private companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}

/** The collections table. Private collections lose their decrypted metadata before they're written. */
class CollectionRepository(session: AccountSession) :
    TypedRowRepository<Collection>(session, RowTables.collections, Collection.serializer(), { persistableCollection(it).copy(bookmarks = null) })

class BookmarkRepository(session: AccountSession) :
    TypedRowRepository<Bookmark>(session, RowTables.bookmarks, Bookmark.serializer())

/** The routes table: envelopes only, so a private route's opened body is dropped before it's written. */
class RouteRepository(session: AccountSession) :
    TypedRowRepository<SavedRoute>(session, RowTables.routes, SavedRoute.serializer(), ::persistableRoute)

/** The canvases table: a private canvas's opened name and body are dropped before it's written. */
class CanvasRepository(session: AccountSession) :
    TypedRowRepository<SavedCanvas>(session, RowTables.canvases, SavedCanvas.serializer(), ::persistableCanvas)
