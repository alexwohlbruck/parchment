package app.parchment.stores

import app.parchment.lib.map.CompassVisibility
import app.parchment.lib.mapstyle.Basemap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapSettingsTest {
    @Test
    fun `terrain on brings 3D buildings on`() {
        val settings = MapSettings(terrain3d = false, buildings3d = false).withTerrain3d(true)
        assertTrue(settings.terrain3d)
        assertTrue(settings.buildings3d)
    }

    @Test
    fun `3D buildings off takes the terrain with them`() {
        val settings = MapSettings().withBuildings3d(false)
        assertFalse(settings.buildings3d)
        assertFalse(settings.terrain3d)
        assertFalse(MapSettings(terrain3d = false).withBuildings3d(true).terrain3d)
    }

    @Test
    fun `reads an unknown basemap as Standard`() {
        assertEquals(Basemap.Standard, MapSettings(basemap = "photo").storedBasemap)
        assertEquals(Basemap.Satellite, MapSettings(basemap = "satellite").storedBasemap)
    }

    @Test
    fun `reads the compass setting by the web's ids, and an unknown one as while rotating`() {
        assertEquals(CompassVisibility.WhileRotating, MapSettings().compassVisibility)
        assertEquals(CompassVisibility.Never, MapSettings(compass = "never").compassVisibility)
        assertEquals(CompassVisibility.WhileRotating, MapSettings(compass = "while-zooming").compassVisibility)
    }
}
