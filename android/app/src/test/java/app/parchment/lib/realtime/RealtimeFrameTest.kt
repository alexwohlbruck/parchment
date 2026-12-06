package app.parchment.lib.realtime

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RealtimeFrameTest {
    @Test
    fun `reads a full frame`() {
        val frame = RealtimeFrame.parse("""{"id":"evt_1","event":"integration:updated","timestamp":"2026-12-06T00:00:00Z","payload":{"integrationId":"x"}}""")
        assertEquals(
            RealtimeFrame("integration:updated", buildJsonObject { put("integrationId", "x") }, "evt_1", "2026-12-06T00:00:00Z"),
            frame,
        )
    }

    @Test
    fun `id, timestamp and payload are optional`() {
        assertEquals(RealtimeFrame("transit:vehicles", JsonNull), RealtimeFrame.parse("""{"event":"transit:vehicles"}"""))
        assertEquals(JsonPrimitive(3), RealtimeFrame.parse("""{"event":"e","payload":3}""")?.payload)
    }

    @Test
    fun `ignores bad JSON, non-objects and frames without an event`() {
        assertNull(RealtimeFrame.parse("not json"))
        assertNull(RealtimeFrame.parse("[1,2]"))
        assertNull(RealtimeFrame.parse("""{"payload":{}}"""))
        assertNull(RealtimeFrame.parse("""{"event":""}"""))
        assertNull(RealtimeFrame.parse("""{"event":4}"""))
    }
}
