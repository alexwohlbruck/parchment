package app.parchment.lib.map

import app.parchment.lib.mapstyle.Terrain3dControls
import app.parchment.lib.mapstyle.TerrainSource
import app.parchment.lib.mapstyle.TerrainSpec

/** The parts of the map engine that 3D terrain touches. */
interface TerrainMap {
    fun hasSource(id: String): Boolean
    fun addTerrainSource(id: String, source: TerrainSource)
    fun removeSource(id: String)
    fun setTerrain(spec: TerrainSpec?)
    fun setCenterClampedToGround(clamped: Boolean)
}

/** Turns 3D terrain on or off, as the web's `setMap3dTerrain`; run after every style load. */
fun setMap3dTerrain(map: TerrainMap, controls: Terrain3dControls, on: Boolean) {
    val present = map.hasSource(controls.sourceId)
    if (on && !present) {
        map.addTerrainSource(controls.sourceId, controls.source)
        map.setTerrain(controls.terrain)
    } else if (!on && present) {
        // A source the terrain still reads can't be removed.
        map.setTerrain(null)
        map.removeSource(controls.sourceId)
    }
    map.setCenterClampedToGround(on)
}
