package app.parchment.stores.preferences

import app.parchment.lib.preferences.isBoolean
import app.parchment.lib.preferences.oneOf
import app.parchment.stores.MapSettings
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SyncedMapTest {
    private val validators = mapOf("compass" to oneOf(listOf("always", "while-rotating", "never")), "roadLabels" to isBoolean)

    @Test
    fun `leaves an unchosen compass out so the account keeps its own`() {
        val sent = syncedMap(validators, MapSettings())
        assertFalse("compass" in sent)
        assertEquals(JsonPrimitive(true), sent["roadLabels"])
    }

    @Test
    fun `sends a compass the user picked`() {
        assertEquals(JsonPrimitive("never"), syncedMap(validators, MapSettings(compass = "never"))["compass"])
    }
}
