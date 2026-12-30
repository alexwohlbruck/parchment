package app.parchment.lib.map

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class Map3dTest {
    @Test
    fun batterySaverHoldsEverythingFlat() {
        assertEquals(Map3d.Flat, map3d(terrain = true, objects = true, buildings = true, shadows = ShadowMode.Always, saving = true))
    }

    @Test
    fun keepsTheSettingsOtherwise() {
        val look = map3d(terrain = false, objects = true, buildings = true, shadows = ShadowMode.Tilted, saving = false)
        assertEquals(Map3d(terrain = false, objects = true, buildings = true, shadows = ShadowMode.Tilted), look)
        assertFalse(look.decks)
        assertTrue(look.copy(terrain = true).decks)
    }
}
