package app.parchment.lib.map

import app.parchment.lib.layers.NOTES_LAYER
import app.parchment.lib.mapdaynight.DAYNIGHT_TEMPLATE_ID
import app.parchment.lib.transit.TRANSIT_GROUP_ID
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
        assertTrue(MapEngineId.Ressel.follows(MapSwitch.Labels))
        assertTrue(MapEngineId.Ressel.follows(MapSwitch.IndoorMaps))
        assertFalse(MapEngineId.Ressel.follows(MapSwitch.Seasons))
        assertTrue(MapEngineId.Ressel.draws(NOTES_LAYER))
        assertTrue(MapEngineId.Ressel.draws(TRANSIT_GROUP_ID))
        assertTrue(MapEngineId.Ressel.draws(DAYNIGHT_TEMPLATE_ID))
        assertFalse(MapEngineId.Ressel.draws("a user's own layer"))
    }
}
