package app.parchment.components.map.engine

import app.parchment.lib.map.MapCamera
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LastViewTest {
    private val look = Look("en,local", "{}", "parchment", dark = true, terrain = true, shadows = false, parts = "{}")
    private val view = LastView("https://tiles", look, 38.9, -77.0, 15.5, 10.0, 40.0, 1000, 2000, 2.625, 1000, 2100)

    @Test
    fun `comes back from its file as it was`() {
        assertEquals(view, Json.decodeFromString(LastView.serializer(), Json.encodeToString(LastView.serializer(), view)))
    }

    @Test
    fun `knows whether the app wants to start at the same place`() {
        assertTrue(view.isAt(MapCamera(38.9, -77.0, 15.5, 10.0, 40.0)))
        assertFalse(view.isAt(MapCamera(38.91, -77.0, 15.5, 10.0, 40.0)))
        assertFalse(view.isAt(MapCamera(38.9, -77.0, 16.0, 10.0, 40.0)))
    }
}
