package app.parchment.lib.map

import app.parchment.lib.mapstyle.MapControls
import app.parchment.lib.mapstyle.TerrainSource
import app.parchment.lib.mapstyle.TerrainSpec
import org.junit.Assert.assertEquals
import org.junit.Test

private fun terrainControls(exaggeration: String = "") = MapControls.parse(
    """
    {"buildings3d":{"layer":"Building 3D","on":{},"off":{}},
     "terrain3d":{"sourceId":"terrain-dem",
      "source":{"type":"raster-dem","tiles":["https://tiles.mapterhorn.com/{z}/{x}/{y}.webp"],"encoding":"terrarium",
                "tileSize":512,"maxzoom":15,"attribution":"© Mapterhorn"},
      "terrain":{"source":"terrain-dem","shading":2.5$exaggeration}}}
    """.trimIndent(),
).terrain3d

private val CONTROLS = terrainControls()

private class FakeTerrainMap(sources: Set<String> = emptySet()) : TerrainMap {
    val sources = sources.toMutableSet()
    val calls = mutableListOf<String>()

    override fun hasSource(id: String) = id in sources
    override fun addTerrainSource(id: String, source: TerrainSource) {
        sources += id
        calls += "add $id"
    }
    override fun removeSource(id: String) {
        check(calls.lastOrNull() == "terrain null") { "removed a source the terrain still reads" }
        sources -= id
        calls += "remove $id"
    }
    override fun setTerrain(spec: TerrainSpec?) {
        calls += "terrain ${spec?.source}"
    }
    override fun setCenterClampedToGround(clamped: Boolean) {
        calls += "clamp $clamped"
    }
}

class Terrain3dTest {
    @Test
    fun `reads the terrain source and settings from controls json`() {
        assertEquals("terrain-dem", CONTROLS.sourceId)
        assertEquals(listOf("https://tiles.mapterhorn.com/{z}/{x}/{y}.webp"), CONTROLS.source.tiles)
        assertEquals("terrarium", CONTROLS.source.encoding)
        assertEquals(512, CONTROLS.source.tileSize)
        assertEquals(15, CONTROLS.source.maxzoom)
        assertEquals("© Mapterhorn", CONTROLS.source.attribution)
        assertEquals(TerrainSpec("terrain-dem", exaggeration = 1.0, shading = 2.5), CONTROLS.terrain)
    }

    @Test
    fun `explicit terrain multipliers survive the controls API`() {
        for (factor in listOf(0.0, 1.2)) {
            val controls = terrainControls(""","exaggeration":$factor""")
            assertEquals(TerrainSpec("terrain-dem", exaggeration = factor, shading = 2.5), controls.terrain)
        }
    }

    @Test
    fun `turning on adds the source, then the terrain, and clamps the centre to the ground`() {
        val map = FakeTerrainMap()
        setMap3dTerrain(map, CONTROLS, on = true)
        assertEquals(listOf("add terrain-dem", "terrain terrain-dem", "clamp true"), map.calls)
    }

    @Test
    fun `turning off clears the terrain before removing its source`() {
        val map = FakeTerrainMap(setOf("terrain-dem"))
        setMap3dTerrain(map, CONTROLS, on = false)
        assertEquals(listOf("terrain null", "remove terrain-dem", "clamp false"), map.calls)
    }

    @Test
    fun `leaves terrain that is already in place alone`() {
        val on = FakeTerrainMap(setOf("terrain-dem"))
        setMap3dTerrain(on, CONTROLS, on = true)
        assertEquals(listOf("clamp true"), on.calls)

        val off = FakeTerrainMap()
        setMap3dTerrain(off, CONTROLS, on = false)
        assertEquals(listOf("clamp false"), off.calls)
    }
}
