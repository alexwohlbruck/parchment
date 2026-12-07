package app.parchment.services.storage

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RowTableTest {
    private lateinit var database: AccountDatabase
    private lateinit var table: RowTable

    @Before
    fun open() {
        database = AccountDatabase.open(context, context.getDatabasePath("account-rows.db"))
        table = RowTable(database, RowTables.collections)
    }

    @After
    fun close() = database.close()

    private fun row(id: String, name: String = id) = buildJsonObject {
        put("id", id)
        put("name", name)
        put("scheme", "server-key")
        put("updatedAt", "2026-12-01T00:00:00Z")
        put("futureField", 1)
    }

    private suspend fun ids() = table.load().map { it["id"]!!.jsonPrimitive.content }

    @Test
    fun `replaceAll keeps the server's order and offline rows in front, newest first`() = runBlocking {
        table.upsert(row("offline-1"))
        table.replaceAll(listOf(row("a"), row("b")))
        table.upsert(row("offline-2"))
        table.replaceAll(listOf(row("b"), row("c")))
        assertEquals(listOf("offline-2", "offline-1", "b", "c"), ids())
    }

    @Test
    fun `rows round-trip with unknown fields, and indexed columns are copied`() = runBlocking {
        table.replaceAll(listOf(row("a")))
        assertEquals(row("a"), table.load().single())
        database.openHelper.readableDatabase.query("SELECT scheme, role, updated_at FROM collections").use {
            it.moveToFirst()
            assertEquals("server-key", it.getString(0))
            assertEquals(true, it.isNull(1))
            assertEquals("2026-12-01T00:00:00Z", it.getString(2))
        }
    }

    @Test
    fun `upsert keeps a row's place and remove is a no-op when missing`() = runBlocking {
        table.replaceAll(listOf(row("a"), row("b")))
        table.upsert(row("a", "renamed"))
        table.upsert(row("c"))
        table.remove("missing")
        assertEquals(listOf("a", "b", "c"), ids())
        assertEquals("renamed", table.load().first()["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun `replaceOffline swaps in the server row and drops a replayed copy`() = runBlocking {
        table.replaceAll(listOf(row("a")))
        table.upsert(row("offline-1"))
        table.upsert(row("s1", "early"))
        table.replaceOffline("offline-1", row("s1", "final"))
        assertEquals(listOf("s1", "a"), ids())
        assertEquals("final", (table.load().first() as JsonObject)["name"]!!.jsonPrimitive.content)
    }
}
