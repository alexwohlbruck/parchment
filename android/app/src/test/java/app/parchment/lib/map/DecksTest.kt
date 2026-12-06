package app.parchment.lib.map

import app.parchment.lib.mapstyle.DeckControls
import app.parchment.lib.mapstyle.MapControls
import app.parchment.lib.mapstyle.TunnelColors
import app.parchment.lib.mapstyle.TunnelControls
import app.parchment.lib.mapstyle.Terrain3dControls
import app.parchment.lib.mapstyle.TerrainSource
import app.parchment.lib.mapstyle.TerrainSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val CONTROLS = MapControls(
    terrain3d = Terrain3dControls("dem", TerrainSource(emptyList(), "terrarium", 512, 15, ""), TerrainSpec("dem")),
    decks = DeckControls("detail", "bridge_decks", "decks=1"),
    tunnels = TunnelControls("https://api.example.com/proxy/barrelman/tunnel_cuts/{z}/{x}/{y}?v=1"),
)
private val COLORS = TunnelColors(1, 2, 3)

class DecksTest {
    @Test
    fun `wanted only with both the terrain and the 3D objects`() {
        assertTrue(decksWanted(terrain3d = true, objects3d = true))
        assertFalse(decksWanted(terrain3d = false, objects3d = true))
        assertFalse(decksWanted(terrain3d = true, objects3d = false))
    }

    @Test
    fun `decks read the detail source and layer and follow the settings`() {
        assertEquals(
            DeckPlan("detail", "bridge_decks", drawn = true, hdRoads = false),
            deckPlan(CONTROLS, deckPieces = true, terrain3d = true, objects3d = true, hdRoads = false),
        )
    }

    @Test
    fun `no decks with the gate off`() {
        assertNull(deckPlan(CONTROLS, deckPieces = true, terrain3d = false, objects3d = true, hdRoads = true))
        assertNull(deckPlan(CONTROLS, deckPieces = true, terrain3d = true, objects3d = false, hdRoads = true))
    }

    @Test
    fun `no decks on a style built without the deck pieces`() {
        assertNull(deckPlan(CONTROLS, deckPieces = false, terrain3d = true, objects3d = true, hdRoads = true))
    }

    @Test
    fun `tunnels follow the same gate`() {
        assertEquals(
            TunnelPlan(CONTROLS.tunnels!!.tiles, objects = true, colors = COLORS),
            tunnelPlan(CONTROLS, terrain3d = true, objects3d = true, colors = COLORS),
        )
        assertNull(tunnelPlan(CONTROLS, terrain3d = false, objects3d = true, colors = COLORS))
        assertNull(tunnelPlan(CONTROLS, terrain3d = true, objects3d = false, colors = COLORS))
    }

    @Test
    fun `neither on an export that predates them`() {
        val old = CONTROLS.copy(decks = null, tunnels = null)
        assertNull(deckPlan(old, deckPieces = true, terrain3d = true, objects3d = true, hdRoads = true))
        assertNull(tunnelPlan(old, terrain3d = true, objects3d = true, colors = null))
    }
}
