package app.parchment.stores.recents

import app.parchment.lib.api.NetworkErrorKind
import app.parchment.lib.api.NetworkException
import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.recents.decodeRecentSearch
import app.parchment.lib.recents.recentSearchIdentity
import app.parchment.lib.recents.toJson
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The service cases from the web's recents-blob.service.test.ts, over a fake blob and local copy. */
@OptIn(ExperimentalCoroutinesApi::class)
class RecentsListTest {
    private class FakeBackend(var blob: JsonElement? = null, override var hasKeys: Boolean = true) : RecentsBackend {
        val saves = mutableListOf<JsonElement>()
        val local = mutableMapOf<String, ByteArray>()
        var failLoad: Exception? = null
        var failSave = false

        override suspend fun load(blobType: String): JsonElement? {
            failLoad?.let { throw it }
            return blob
        }

        override suspend fun save(blobType: String, value: JsonElement) {
            if (failSave) error("offline")
            saves += value
            blob = value
        }

        override suspend fun readLocal(key: String) = local[key]

        override fun writeLocal(key: String, bytes: ByteArray) {
            local[key] = bytes
        }
    }

    private fun search(query: String, at: Long) = RecentSearchEntry(query = query, at = at, kind = "text")

    private fun blobOf(vararg queries: String) = JsonObject(
        mapOf("version" to JsonPrimitive(1), "entries" to JsonArray(queries.mapIndexed { i, q -> search(q, i.toLong()).toJson() })),
    )

    private fun TestScope.list() = RecentsList("search-history", this, ::decodeRecentSearch, { it.toJson() }, ::recentSearchIdentity, debounceMs = 1_500, log = { _, _ -> })

    private fun queries(value: JsonElement) = value.jsonObject.getValue("entries").jsonArray.map { it.jsonObject.getValue("query").jsonPrimitive.content }

    @Test
    fun `hydrate is empty when no blob exists`() = runTest {
        val list = list()
        list.open(FakeBackend())
        list.hydrate()
        assertTrue(list.entries.value.isEmpty())
    }

    @Test
    fun `hydrate merges the server's entries before the local ones`() = runTest {
        val backend = FakeBackend(blobOf("bakery", "cafe"))
        backend.local["blob:search-history"] = blobOf("parks", "Cafe").toString().toByteArray()
        val list = list()
        list.open(backend)
        list.hydrate()
        assertEquals(listOf("bakery", "parks", "Cafe"), list.entries.value.map { it.query })
        assertEquals(listOf("bakery", "parks", "Cafe"), queries(Json.parseToJsonElement(backend.local.getValue("blob:search-history").decodeToString())))
    }

    @Test
    fun `record saves once, after the debounce, oldest first`() = runTest {
        val backend = FakeBackend()
        val list = list()
        list.open(backend)
        list.record(search("cafe", 1))
        advanceTimeBy(1_000)
        list.record(search("parks", 2))
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(backend.saves.isEmpty())
        advanceTimeBy(600)
        runCurrent()
        assertEquals(listOf(listOf("cafe", "parks")), backend.saves.map(::queries))
    }

    @Test
    fun `forget drops the entry and saves the rest, forgetting nothing saves nothing`() = runTest {
        val backend = FakeBackend()
        val list = list()
        list.open(backend)
        list.record(search("cafe", 1))
        list.record(search("parks", 2))
        advanceTimeBy(2_000)
        runCurrent()
        backend.saves.clear()
        assertTrue(!list.forget("text:missing"))
        advanceTimeBy(2_000)
        runCurrent()
        assertTrue(backend.saves.isEmpty())
        assertTrue(list.forget("text:cafe"))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(listOf("parks")), backend.saves.map(::queries))
    }

    @Test
    fun `the local copy survives when the server can't be reached`() = runTest {
        val backend = FakeBackend()
        backend.local["blob:search-history"] = blobOf("cafe").toString().toByteArray()
        backend.failLoad = NetworkException(NetworkErrorKind.Offline)
        val list = list()
        list.open(backend)
        list.hydrate()
        assertEquals(listOf("cafe"), list.entries.value.map { it.query })
    }

    @Test
    fun `a failed save is sent again on the next flush`() = runTest {
        val backend = FakeBackend()
        val list = list()
        list.open(backend)
        backend.failSave = true
        list.record(search("cafe", 1))
        advanceTimeBy(2_000)
        runCurrent()
        assertTrue(backend.saves.isEmpty())
        backend.failSave = false
        list.flush()
        assertEquals(listOf(listOf("cafe")), backend.saves.map(::queries))
    }

    @Test
    fun `without keys it keeps the local copy and never writes the server`() = runTest {
        val backend = FakeBackend(blobOf("server"), hasKeys = false)
        val list = list()
        list.open(backend)
        list.hydrate()
        list.record(search("cafe", 1))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf("cafe"), list.entries.value.map { it.query })
        assertTrue(backend.saves.isEmpty())
    }

    @Test
    fun `one account's entries never carry into the next`() = runTest {
        val list = list()
        list.open(FakeBackend(blobOf("first")))
        list.hydrate()
        list.close()
        list.open(FakeBackend())
        assertTrue(list.entries.value.isEmpty())
    }
}
