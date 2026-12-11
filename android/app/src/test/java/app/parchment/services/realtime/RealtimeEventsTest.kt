package app.parchment.services.realtime

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeEventsTest {
    private val errors = mutableListOf<String>()
    private val events = RealtimeEvents { message, _ -> errors += message }

    @Test
    fun `routes an event to the single matching handler`() {
        val seen = mutableListOf<JsonElement>()
        events.register("ownerA", mapOf("e:1" to { payload -> seen += payload }))
        val payload = buildJsonObject { put("hello", "world") }
        events.dispatch("e:1", payload)
        assertEquals(listOf<JsonElement>(payload), seen)
    }

    @Test
    fun `routes the same event to every owner in registration order`() {
        val order = mutableListOf<String>()
        events.register("ownerA", mapOf("shared:event" to { _ -> order += "a" }))
        events.register("ownerB", mapOf("shared:event" to { _ -> order += "b" }))
        events.dispatch("shared:event", JsonPrimitive(42))
        assertEquals(listOf("a", "b"), order)
    }

    @Test
    fun `unknown events are no-ops`() {
        events.register("o", mapOf("e:1" to { _ -> error("should not run") }))
        events.dispatch("nothing:here", JsonPrimitive(0))
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `re-registering an owner replaces its map in place`() {
        val order = mutableListOf<String>()
        events.register("o", mapOf("e:1" to { _ -> order += "first" }))
        events.register("p", mapOf("e:1" to { _ -> order += "p" }))
        events.register("o", mapOf("e:1" to { _ -> order += "second" }))
        events.dispatch("e:1", JsonPrimitive(0))
        assertEquals(listOf("second", "p"), order)
    }

    @Test
    fun `a throwing handler doesn't block other owners`() {
        var good = false
        events.register("bad", mapOf("e:1" to { _ -> throw IllegalStateException("boom") }))
        events.register("good", mapOf("e:1" to { _ -> good = true }))
        events.dispatch("e:1", JsonPrimitive(0))
        assertTrue(good)
        assertEquals(listOf("bad's handler for e:1 threw"), errors)
    }

    @Test
    fun `unregister removes an owner, and first puts a new one ahead`() {
        events.register("x", mapOf("a:b" to { _ -> }))
        events.register("y", mapOf("a:b" to { _ -> }))
        events.unregister("x")
        events.register("debug", emptyMap(), first = true)
        assertEquals(listOf("debug", "y"), events.owners)
    }
}
