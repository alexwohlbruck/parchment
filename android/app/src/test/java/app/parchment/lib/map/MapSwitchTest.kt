package app.parchment.lib.map

import app.parchment.lib.layers.NOTES_LAYER
import app.parchment.lib.mapdaynight.DAYNIGHT_TEMPLATE_ID
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapSwitchTest {
    @Test
    fun `MapLibre follows every switch and draws every layer`() {
        assertTrue(MapSwitch.entries.all(MapEngineId.MapLibre::follows))
        assertTrue(MapEngineId.MapLibre.draws(DAYNIGHT_TEMPLATE_ID))
    }

    @Test
    fun `Ressel shows only what it can follow and draw`() {
        assertFalse(MapEngineId.Ressel.follows(MapSwitch.Labels))
        assertTrue(MapEngineId.Ressel.draws(NOTES_LAYER))
        assertFalse(MapEngineId.Ressel.draws(DAYNIGHT_TEMPLATE_ID))
    }
}
