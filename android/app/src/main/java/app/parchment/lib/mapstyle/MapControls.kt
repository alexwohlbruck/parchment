package app.parchment.lib.mapstyle

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * `controls.json`: the sources and settings the map's toggles add at runtime, from the web's `lib/map-style`.
 * [isolatedCollisionLayers] are the symbol layers that declutter only among themselves, the web's
 * `ISOLATED_COLLISION_LAYERS` map option.
 */
@Serializable
data class MapControls(
    val terrain3d: Terrain3dControls,
    val isolatedCollisionLayers: List<String> = emptyList(),
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): MapControls = json.decodeFromString(text)
    }
}

/** The raster-dem source behind 3D terrain and the terrain that reads it, as `lib/map-style/terrain.ts` describes them. */
@Serializable
data class Terrain3dControls(
    val sourceId: String,
    val source: TerrainSource,
    val terrain: TerrainSpec,
)

@Serializable
data class TerrainSource(
    val tiles: List<String>,
    val encoding: String,
    val tileSize: Int,
    val maxzoom: Int,
    val attribution: String,
)

@Serializable
data class TerrainSpec(
    val source: String,
    val exaggeration: Double = 1.0,
    val shading: Double = 0.0,
)
