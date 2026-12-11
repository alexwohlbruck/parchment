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
    /** The building shading per flavor (`light`, `dark`), from the web's `building-shade.ts`. */
    val shading: Map<String, FlavorShading> = emptyMap(),
    /** Each shadow mode as the engine's visibility settings, keyed by the stored mode. */
    val shadowModes: Map<String, ShadowModeShading> = emptyMap(),
    val layerAppearances: LayerAppearanceCatalog = LayerAppearanceCatalog(),
    val temporalLayers: List<TemporalLayer> = emptyList(),
    val globeSky: GlobeSkyControls = GlobeSkyControls(),
    val landmarks: LandmarkControls? = null,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): MapControls = json.decodeFromString(text)
    }
}

/** The map styles whose globe floats on the page rather than in space; empty in an export that predates them. */
@Serializable
data class GlobeSkyControls(val hiddenStyles: List<String> = emptyList())

/**
 * The landmarks' placements source and their surface colours (18 floats, the engine's order) per map style and
 * flavor: `held` with seasons off, `seasonal` sampled evenly through the plants' year from January 1st.
 */
@Serializable
data class LandmarkControls(
    val sourceId: String,
    val sourceLayer: String,
    val surfaces: Map<String, Map<String, LandmarkSurfaceTable>> = emptyMap(),
)

@Serializable
data class LandmarkSurfaceTable(val held: List<Float>, val seasonal: List<List<Float>>)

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

/**
 * A flavor's building shading: the engine's options (`edgeWidth` in CSS pixels), each map style's tints over them,
 * and the style light's intensity.
 */
@Serializable
data class FlavorShading(
    val options: ShadingTuning,
    val themes: Map<String, ShadingTuning> = emptyMap(),
    val styleLightIntensity: Double = 0.5,
)

/** The engine's shading options the web tunes, each unset where the engine's default stands. */
@Serializable
data class ShadingTuning(
    val shadowOffset: List<Double>? = null,
    val edgeWidth: Double? = null,
    val band: Double? = null,
    val fadeZoom: Double? = null,
    val topDownOpacity: Double? = null,
    val aoRadiusMin: Double? = null,
    val aoRadiusMax: Double? = null,
    val shadowAlpha: Double? = null,
    val aoIntensity: Double? = null,
    val strength: Double? = null,
    val edge: Double? = null,
    val sunTint: List<Double>? = null,
    val skyTint: List<Double>? = null,
    val shadowColor: List<Double>? = null,
    val wallRise: Double? = null,
    val roofLift: Double? = null,
    val lightIntensity: Double? = null,
    val spillColor: List<Double>? = null,
    val lightBlur: Double? = null,
    val facades: FacadeTuning? = null,
) {
    /** These options with every field [over] sets taken from it. */
    fun overlaid(over: ShadingTuning) = ShadingTuning(
        shadowOffset = over.shadowOffset ?: shadowOffset,
        edgeWidth = over.edgeWidth ?: edgeWidth,
        band = over.band ?: band,
        fadeZoom = over.fadeZoom ?: fadeZoom,
        topDownOpacity = over.topDownOpacity ?: topDownOpacity,
        aoRadiusMin = over.aoRadiusMin ?: aoRadiusMin,
        aoRadiusMax = over.aoRadiusMax ?: aoRadiusMax,
        shadowAlpha = over.shadowAlpha ?: shadowAlpha,
        aoIntensity = over.aoIntensity ?: aoIntensity,
        strength = over.strength ?: strength,
        edge = over.edge ?: edge,
        sunTint = over.sunTint ?: sunTint,
        skyTint = over.skyTint ?: skyTint,
        shadowColor = over.shadowColor ?: shadowColor,
        wallRise = over.wallRise ?: wallRise,
        roofLift = over.roofLift ?: roofLift,
        lightIntensity = over.lightIntensity ?: lightIntensity,
        spillColor = over.spillColor ?: spillColor,
        lightBlur = over.lightBlur ?: lightBlur,
        facades = over.facades ?: facades,
    )
}

/** The web app's facade wall shader for a flavor; colours are sRGB 0–1. */
@Serializable
data class FacadeTuning(
    val glass: List<Double>,
    val glassMix: Double,
    val night: Double,
    val windowLight: List<Double>,
    val windowGlow: Double,
    val litScale: Double,
)

/** A shadow mode as the engine sees it: a fixed visibility, or the pitches in degrees it eases in over. */
@Serializable
data class ShadowModeShading(val visibility: Double? = null, val visibilityPitchRamp: List<Double>? = null)
