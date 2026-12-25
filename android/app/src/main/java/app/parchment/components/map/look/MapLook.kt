package app.parchment.components.map.look

import android.graphics.Color
import app.parchment.components.map.LoadedStyle
import app.parchment.components.map.MapCanvasStyle
import app.parchment.components.map.paintValues
import app.parchment.lib.map.DeckPlan
import app.parchment.lib.map.ShadeOverrides
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.map.TerrainMap
import app.parchment.lib.map.TunnelPlan
import app.parchment.lib.map.buildingShading
import app.parchment.lib.map.camera.BUILDING_ROOF_EDGE_LAYER
import app.parchment.lib.map.deckPlan
import app.parchment.lib.map.lighting.castShadow
import app.parchment.lib.map.lighting.sunPosition
import app.parchment.lib.map.setMap3dTerrain
import app.parchment.lib.map.shadingTuning
import app.parchment.lib.map.tunnelPlan
import app.parchment.lib.mapobjects.LandmarkSettings
import app.parchment.lib.mapobjects.landmarkSettings
import app.parchment.lib.mapobjects.objectSettings
import app.parchment.lib.mapobjects.objectsShown
import app.parchment.lib.mapstyle.Buildings3dControls
import app.parchment.lib.mapstyle.TerrainSource
import app.parchment.lib.mapstyle.TerrainSpec
import app.parchment.services.map.MapEngineAssets
import app.parchment.stores.developer.ShadeTunerStore
import java.time.LocalDate
import org.maplibre.android.maps.DeckOptions
import org.maplibre.android.maps.LandmarkOptions
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.ObjectOptions
import org.maplibre.android.maps.Style
import org.maplibre.android.maps.TunnelOptions
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.light.Position
import org.maplibre.android.style.sources.RasterDemSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.android.style.terrain.Terrain

/** The sun moves a quarter of a degree a minute. */
const val SUN_TICK_MS = 60_000L

private const val BUILDING_2D_LAYER = "Building"
private const val BUILDING_2D_FLAT_JSON =
    """{"paint":{"fill-opacity":["interpolate",["linear"],["zoom"],13,0,13.5,["case",["any",["boolean",["feature-state","replaced"],false],["boolean",["feature-state","inside"],false]],0,0.3]]}}"""

/**
 * The basemap's look on one engine, as the phone's map draws it: collisions, haze, layer visibility, 3D or flat
 * buildings, terrain, bridge decks, tunnels, 3D objects, landmarks and building shading. The phone and the car share it.
 */
internal class MapLook(private val map: MapLibreMap, private val assets: MapEngineAssets, private val tuner: ShadeTunerStore) {
    private var buildingsStyle: Style? = null
    private var buildingsShown: Boolean? = null
    private var flatMaxZoom = 15f
    private var flatOpacity: Expression? = null

    /** Before `setStyle`. */
    fun prepare(source: MapCanvasStyle) = map.setIsolatedCollisionLayers(source.controls.isolatedCollisionLayers)

    /** In the `setStyle` callback, before the style's first frame. */
    fun styleLoaded(style: Style, source: MapCanvasStyle, visibility: Map<String, Boolean>, buildings3d: Boolean) {
        map.terrainHazeColor = source.fogColor ?: Color.TRANSPARENT
        style.applyLayerVisibility(visibility)
        setBuildings3d(style, source.controls.buildings3d, buildings3d)
    }

    /** The 3D buildings and their roof edges, or the 2D footprints drawn flat at every zoom in their place. */
    fun setBuildings3d(style: Style, controls: Buildings3dControls?, shown: Boolean) {
        if (controls == null || (buildingsStyle === style && buildingsShown == shown)) return
        val layer3d = style.getLayer(controls.layer)
        val roofEdge = style.getLayer(BUILDING_ROOF_EDGE_LAYER)
        val layer2d = style.getLayer(BUILDING_2D_LAYER) as? FillLayer
        if (layer2d != null && buildingsStyle !== style) {
            flatMaxZoom = layer2d.maxZoom
            flatOpacity = layer2d.fillOpacity.expression
        }
        buildingsStyle = style
        buildingsShown = shown
        val visibility = PropertyFactory.visibility(if (shown) Property.VISIBLE else Property.NONE)
        if (shown) layer3d?.setProperties(visibility, *paintValues(controls.on)) else layer3d?.setProperties(visibility)
        roofEdge?.setProperties(visibility)
        if (layer2d == null) return
        if (shown) {
            layer2d.maxZoom = flatMaxZoom
            flatOpacity?.let { layer2d.setProperties(PropertyFactory.fillOpacity(it)) }
        } else {
            layer2d.maxZoom = 24f
            style.setLayerPropertiesFromJson(BUILDING_2D_LAYER, BUILDING_2D_FLAT_JSON)
        }
    }

    fun setTerrain(loaded: LoadedStyle, terrain3d: Boolean, objects3d: Boolean) {
        val source = loaded.source
        setMap3dTerrain(EngineTerrainMap(map, loaded.style), source.controls.terrain3d, terrain3d)
        map.setDecks(deckPlan(source.controls, source.deckPieces, terrain3d, objects3d, source.hdRoads)?.toDeckOptions())
        map.setTunnels(tunnelPlan(source.controls, terrain3d, objects3d, source.standard)?.toTunnelOptions())
    }

    suspend fun setObjects(loaded: LoadedStyle, objects3d: Boolean, seasons: Boolean, reducedMotion: Boolean) {
        val shown = objectsShown(objects3d, loaded.source.standard)
        val latitude = map.cameraPosition.target?.latitude ?: 0.0
        val settings = if (shown) objectSettings(loaded.source.flavor == "dark", seasons, LocalDate.now(), latitude) else null
        val landmarks = landmarkSettings(
            loaded.source.controls.landmarks, { loaded.style.getSource(it) != null }, settings, loaded.source.mapStyle, reducedMotion,
        )
        map.setLandmarks(landmarks?.toLandmarkOptions())
        val models = if (shown) assets.modelPack() else null
        if (models == null || settings == null) {
            if (map.objects != null) map.setObjects(null)
            return
        }
        map.setObjects(
            ObjectOptions(models).withDark(settings.dark).withSeasons(settings.seasons, settings.year)
                .withOpacity(settings.opacity).withReducedMotion(reducedMotion),
        )
    }

    /**
     * The 3D buildings' shading, as the web's `applyBuildingShade`, from the flavor's tuning. Returns the refresh that
     * moves the sun and the style light to the camera and [now], to run when the camera rests and every [SUN_TICK_MS];
     * null, with the shading cleared, when the buildings or the style draw none.
     */
    fun shade(loaded: LoadedStyle, buildings3d: Boolean, shadows: ShadowMode, screenScale: Double, overrides: ShadeOverrides, now: () -> Long): (() -> Unit)? {
        val source = loaded.source
        val layer = source.controls.buildings3d?.layer?.let { loaded.style.getLayerAs<FillExtrusionLayer>(it) }
        if (!buildings3d || layer == null || source.controls.shading[source.flavor] == null) {
            map.setShading(null)
            return null
        }
        return refresh@{
            if (!loaded.style.isFullyLoaded) return@refresh
            val center = map.cameraPosition.target ?: return@refresh
            val sun = sunPosition(now(), center.latitude, center.longitude)
            val shading = buildingShading(
                source.controls, source.flavor, source.mapStyle, shadows,
                castShadow(now(), center.latitude, center.longitude, overrides.sun ?: sun),
                minZoom = layer.minZoom.toDouble(),
                screenScale = screenScale,
                opacity = (layer.fillExtrusionOpacity.value as? Number)?.toDouble() ?: 1.0,
                overrides = overrides,
            ) ?: return@refresh
            tuner.record(shadingTuning(source.controls, source.flavor, source.mapStyle), source.controls.shading[source.flavor]?.styleLightIntensity, sun)
            map.setShading(shading.toEngine())
            loaded.style.light?.apply {
                anchor = Property.ANCHOR_MAP
                val (radial, azimuthal, polar) = shading.light.position
                position = Position(radial.toFloat(), azimuthal.toFloat(), polar.toFloat())
                intensity = shading.light.intensity.toFloat()
            }
        }
    }
}

/** A layer stays hidden while any of its groups is off. */
internal fun Style.applyLayerVisibility(visibility: Map<String, Boolean>) {
    for ((id, visible) in visibility) {
        getLayer(id)?.setProperties(PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE))
    }
}

private class EngineTerrainMap(private val map: MapLibreMap, private val style: Style) : TerrainMap {
    override fun hasSource(id: String) = style.getSource(id) != null

    override fun addTerrainSource(id: String, source: TerrainSource) {
        val tiles = TileSet("2.2.0", *source.tiles.toTypedArray()).apply {
            encoding = source.encoding
            maxZoom = source.maxzoom.toFloat()
            attribution = source.attribution
        }
        style.addSource(RasterDemSource(id, tiles, source.tileSize))
    }

    override fun removeSource(id: String) {
        style.removeSource(id)
    }

    override fun setTerrain(spec: TerrainSpec?) {
        style.setTerrain(spec?.let { Terrain(it.source, it.exaggeration.toFloat(), it.shading.toFloat()) })
    }

    override fun setCenterClampedToGround(clamped: Boolean) {
        map.centerClampedToGround = clamped
    }
}

private fun DeckPlan.toDeckOptions() = DeckOptions(detailSource)
    .withDeckSourceLayer(deckSourceLayer)
    .withDrawn(drawn)
    .withHdRoads(hdRoads)

private fun LandmarkSettings.toLandmarkOptions() = LandmarkOptions()
    .withSourceId(sourceId)
    .withSourceLayer(sourceLayer)
    .withDark(dark)
    .withOpacity(opacity)
    .withReducedMotion(reducedMotion)
    .withIndoorBuildings(indoorBuildings.toTypedArray())
    .withSurfaces(surfaces)

private fun TunnelPlan.toTunnelOptions() = TunnelOptions(tilesUrl, null, null, null, null, objects)
