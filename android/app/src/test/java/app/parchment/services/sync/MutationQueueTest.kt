package app.parchment.services.sync

import app.parchment.lib.api.ApiException
import app.parchment.lib.api.NetworkErrorKind
import app.parchment.lib.api.NetworkException
import app.parchment.services.connectivity.ConnectivityService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ports of the web's sync.store.test.ts, over an in-memory [QueueStorage] that outlives a queue instance. */
@OptIn(ExperimentalCoroutinesApi::class)
class MutationQueueTest {
    private class MemoryStorage : QueueStorage {
        val rows = mutableListOf<QueuedMutation>()
        val ids = mutableMapOf<String, String>()
        override suspend fun load(): List<QueuedMutation> {
            rows.replaceAll { if (it.status == MutationStatus.Syncing) it.copy(status = MutationStatus.Pending) else it }
            return rows.toList()
        }
        override suspend fun insert(entry: QueuedMutation) {
            rows += entry
        }
        override suspend fun replaceBody(entry: QueuedMutation) = setStatus(entry)
        override suspend fun setStatus(entry: QueuedMutation) {
            rows.replaceAll { if (it.id == entry.id) entry else it }
        }
        override suspend fun delete(id: String) {
            rows.removeAll { it.id == id }
        }
        override suspend fun offlineIds() = ids.toMap()
        override suspend fun mapId(tempId: String, serverId: String) {
            ids[tempId] = serverId
        }
        override suspend fun clearOfflineIds() = ids.clear()
    }

    private class Harness(scope: TestScope, val storage: MemoryStorage = MemoryStorage()) {
        val registry = MutationRegistry()
        val connectivity = ConnectivityService(scope.backgroundScope, probe = { false }).also { it.reportUnreachable() }
        val queue = MutationQueue(registry, connectivity, scope.backgroundScope, log = {})

        suspend fun open() = queue.open(storage)

        fun online() = connectivity.reportReachable()

        fun handler(rollback: (JsonElement) -> Unit = {}, execute: suspend (JsonElement, MutationContext) -> Unit) =
            object : MutationHandler {
                override suspend fun execute(payload: JsonElement, ctx: MutationContext) = execute(payload, ctx)
                override fun rollback(payload: JsonElement) = rollback(payload)
            }
    }

    private fun payload(vararg pairs: Pair<String, String>): JsonObject = buildJsonObject { pairs.forEach { (k, v) -> put(k, v) } }

    private val JsonElement.step get() = jsonObject["step"]!!.jsonPrimitive.content

    @Test
    fun `replays queued mutations in order once online`() = runTest {
        val h = Harness(this)
        val calls = mutableListOf<String>()
        h.registry.register("t", h.handler { p, _ -> calls += p.step })
        h.open()
        h.queue.enqueue("t", payload("step" to "a"), "A")
        h.queue.enqueue("t", payload("step" to "b"), "B")
        assertEquals(2, h.queue.entries.value.size)
        h.online()
        runCurrent()
        assertEquals(listOf("a", "b"), calls)
        assertTrue(h.queue.entries.value.isEmpty())
        assertTrue(h.storage.rows.isEmpty())
    }

    @Test
    fun `a retriable failure leaves the entry pending`() = runTest {
        val h = Harness(this)
        h.registry.register("t", h.handler { _, _ -> throw NetworkException(NetworkErrorKind.Timeout) })
        h.open()
        h.queue.enqueue("t", payload(), "A")
        h.online()
        runCurrent()
        val entry = h.queue.entries.value.single()
        assertEquals(MutationStatus.Pending, entry.status)
        assertEquals(1, entry.attempts)
    }

    @Test
    fun `a definitive failure rolls back and marks the entry failed`() = runTest {
        val h = Harness(this)
        val rolledBack = mutableListOf<JsonElement>()
        h.registry.register("t", h.handler(rollback = { rolledBack += it }) { _, _ -> throw ApiException(422, "nope") })
        h.open()
        h.queue.enqueue("t", payload("x" to "1"), "A")
        h.online()
        runCurrent()
        assertEquals(listOf<JsonElement>(payload("x" to "1")), rolledBack)
        val entry = h.queue.entries.value.single()
        assertEquals(MutationStatus.Failed, entry.status)
        assertEquals("HTTP 422", entry.error)
        assertEquals(MutationStatus.Failed, h.storage.rows.single().status)
    }

    @Test
    fun `a failed entry keeps later entries flowing`() = runTest {
        val h = Harness(this)
        var good = false
        h.registry.register("bad", h.handler { _, _ -> throw ApiException(400) })
        h.registry.register("good", h.handler { _, _ -> good = true })
        h.open()
        h.queue.enqueue("bad", payload(), "bad")
        h.queue.enqueue("good", payload(), "good")
        h.online()
        runCurrent()
        assertTrue(good)
        assertEquals(MutationStatus.Failed, h.queue.entries.value.single().status)
    }

    @Test
    fun `cancel rolls back and removes a pending entry`() = runTest {
        val h = Harness(this)
        val rolledBack = mutableListOf<JsonElement>()
        h.registry.register("t", h.handler(rollback = { rolledBack += it }) { _, _ -> })
        h.open()
        val id = h.queue.enqueue("t", payload("x" to "2"), "A")
        h.queue.cancel(id)
        assertEquals(listOf<JsonElement>(payload("x" to "2")), rolledBack)
        assertTrue(h.queue.entries.value.isEmpty())
    }

    @Test
    fun `retry re-queues a failed entry and replays it`() = runTest {
        val h = Harness(this)
        var calls = 0
        h.registry.register("t", h.handler { _, _ -> if (calls++ == 0) throw ApiException(400) })
        h.open()
        val id = h.queue.enqueue("t", payload(), "A")
        h.online()
        runCurrent()
        assertEquals(MutationStatus.Failed, h.queue.entries.value.single().status)
        h.queue.retry(id)
        runCurrent()
        assertTrue(h.queue.entries.value.isEmpty())
    }

    @Test
    fun `temp ids map to server ids across dependent entries, and clear with the queue`() = runTest {
        val h = Harness(this)
        val seen = mutableListOf<String>()
        h.registry.register("create", h.handler { p, ctx -> ctx.mapId(p.jsonObject["tempId"]!!.jsonPrimitive.content, "server-1") })
        h.registry.register("update", h.handler { p, ctx ->
            assertEquals(mapOf("offline-abc" to "server-1"), h.storage.ids)
            seen += ctx.resolveId(p.jsonObject["id"]!!.jsonPrimitive.content)
        })
        h.open()
        h.queue.enqueue("create", payload("tempId" to "offline-abc"), "create")
        h.queue.enqueue("update", payload("id" to "offline-abc"), "update")
        h.online()
        runCurrent()
        assertEquals(listOf("server-1"), seen)
        assertTrue(h.storage.ids.isEmpty())
    }

    @Test
    fun `entries persist, and interrupted syncing entries resume as pending`() = runTest {
        val storage = MemoryStorage()
        val first = Harness(this, storage)
        first.open()
        first.queue.enqueue("t", payload(), "A")
        storage.rows.replaceAll { it.copy(status = MutationStatus.Syncing) }

        val reloaded = Harness(this, storage)
        reloaded.open()
        val entry = reloaded.queue.entries.value.single()
        assertEquals("A", entry.label)
        assertEquals(MutationStatus.Pending, entry.status)
    }

    @Test
    fun `opening with pending entries replays them once online`() = runTest {
        val storage = MemoryStorage()
        Harness(this, storage).apply { open(); queue.enqueue("t", payload("step" to "a"), "A") }
        val relaunched = Harness(this, storage)
        val calls = mutableListOf<String>()
        relaunched.registry.register("t", relaunched.handler { p, _ -> calls += p.step })
        relaunched.online()
        relaunched.open()
        runCurrent()
        assertEquals(listOf("a"), calls)
    }

    @Test
    fun `enqueueLatest coalesces repeated saves of the same thing`() = runTest {
        val h = Harness(this)
        val executed = mutableListOf<String>()
        h.registry.register("t", h.handler { p, _ -> executed += p.jsonObject["body"]!!.jsonPrimitive.content })
        h.open()
        h.queue.enqueueLatest("t", "canvas:1", payload("body" to "v1"), "Canvas")
        h.queue.enqueueLatest("t", "canvas:1", payload("body" to "v2"), "Canvas")
        h.queue.enqueueLatest("t", "canvas:1", payload("body" to "v3"), "Canvas")
        h.queue.enqueueLatest("t", "canvas:2", payload("body" to "other"), "Canvas")
        assertEquals(2, h.queue.entries.value.size)
        assertEquals(2, h.storage.rows.size)
        h.online()
        runCurrent()
        assertEquals(listOf("v3", "other"), executed)
    }

    @Test
    fun `cancelPendingCreate drops a create that never reached the server`() = runTest {
        val h = Harness(this)
        h.open()
        h.queue.enqueue("t", payload("tempId" to "offline-1"), "Create")
        assertTrue(h.queue.hasPendingFor("offline-1"))
        assertTrue(h.queue.cancelPendingCreate("t", "offline-1"))
        assertTrue(h.queue.entries.value.isEmpty())
        assertFalse(h.queue.cancelPendingCreate("t", "server-1"))
    }

    @Test
    fun `keeps entries whose handler this build doesn't know`() = runTest {
        val h = Harness(this)
        h.open()
        h.queue.enqueue("unknown:mutation", JsonPrimitive("x"), "Mystery")
        h.online()
        runCurrent()
        assertEquals(1, h.queue.entries.value.size)
    }

    @Test
    fun `closing the account empties memory and stops the flush`() = runTest {
        val h = Harness(this)
        h.open()
        h.queue.enqueue("t", payload(), "A")
        h.queue.close()
        assertTrue(h.queue.entries.value.isEmpty())
        h.online()
        runCurrent()
        assertEquals(1, h.storage.rows.size)
    }
}
