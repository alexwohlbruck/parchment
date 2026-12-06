package app.parchment.lib.mapstyle

import app.parchment.lib.layers.LayerAppearanceCatalog
import app.parchment.lib.maptime.TemporalLayer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * `controls.json`: the sources and settings the map's toggles add at runtime, from the web's `lib/map-style`.
 * [isolatedCollisionLayers] are the symbol layers that declutter only among themselves, the web's
 * `ISOLATED_COLLISION_LAYERS` map option. [layerAppearances] and [temporalLayers] describe the built-in layers.
 */
@Serializable
data class MapControls(
    val terrain3d: Terrain3dControls,
    val isolatedCollisionLayers: List<String> = emptyList(),
    val decks: DeckControls? = null,
    val tunnels: TunnelControls? = null,
    val buildings3d: Buildings3dControls? = null,
    val layerAppearances: LayerAppearanceCatalog = LayerAppearanceCatalog(),
    val temporalLayers: List<TemporalLayer> = emptyList(),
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

/** Where the detail tiles carry the bridge decks, and the parameter that asks for them, as `lib/map-style` exports them. */
@Serializable
data class DeckControls(
    val detailSource: String,
    val deckSourceLayer: String,
    val tileParam: String,
)

/** Barrelman's `tunnel_cuts` tile URL. */
@Serializable
data class TunnelControls(val tiles: String)

/** The 3D buildings layer and the paint that raises or flattens it. */
@Serializable
data class Buildings3dControls(val layer: String, val on: JsonObject, val off: JsonObject)
