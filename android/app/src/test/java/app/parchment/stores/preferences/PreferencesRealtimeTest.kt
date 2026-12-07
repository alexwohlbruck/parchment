package app.parchment.stores.preferences

import app.parchment.services.realtime.RealtimeEvents
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class PreferencesRealtimeTest {
    private val adopted = mutableListOf<JsonObject>()
    private var refetched = 0
    private val events = RealtimeEvents().apply {
        val owner = PreferencesRealtime("mine", { adopted += it }, { refetched++ })
        register(owner.owner, owner.handlers())
    }

    private fun push(origin: String?) = buildJsonObject {
        put("unitSystem", "imperial")
        putJsonObject("app") { putJsonObject("theme") { put("accentColor", "teal") } }
        if (origin != null) put("origin", origin)
    }

    @Test
    fun `adopts another client's save without its origin`() {
        events.dispatch("preferences:updated", push("theirs"))
        assertEquals(listOf(push(null)), adopted)
    }

    @Test
    fun `adopts a save that names no origin`() {
        events.dispatch("preferences:updated", push(null))
        assertEquals(1, adopted.size)
    }

    @Test
    fun `skips the echo of its own save`() {
        events.dispatch("preferences:updated", push("mine"))
        assertEquals(emptyList<JsonObject>(), adopted)
    }

    @Test
    fun `ignores a payload that isn't an object`() {
        events.dispatch("preferences:updated", JsonNull)
        assertEquals(emptyList<JsonObject>(), adopted)
    }

    @Test
    fun `refetches after a reconnect`() {
        events.dispatch(RealtimeEvents.RECONNECTED, JsonObject(emptyMap()))
        assertEquals(1, refetched)
    }
}
