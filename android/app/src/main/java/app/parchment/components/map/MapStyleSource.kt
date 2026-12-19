package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.imagery.imageryLayers
import app.parchment.lib.layers.LayerLibrary
import app.parchment.lib.layers.basemapGroupVisibility
import app.parchment.lib.layers.overlayLayerId
import app.parchment.lib.layers.customOverlays
import app.parchment.lib.layers.overlayLayers
import app.parchment.lib.layers.resolveOverlayPlaceholders
import app.parchment.lib.layers.RuntimeLayer
import app.parchment.lib.layers.runtimeOverlays
import app.parchment.lib.layers.slotAnchors
import app.parchment.lib.layers.withOverlays
import app.parchment.lib.mapdaynight.DAYNIGHT_LAYER_ID
import app.parchment.lib.mapdaynight.DAYNIGHT_TEMPLATE_ID
import app.parchment.lib.mapdaynight.dayNightOverlay
import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.mapstyle.LayerGroups
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.lib.mapstyle.groupedLayerVisibility
import app.parchment.lib.transit.portolan.PortolanLayers
import app.parchment.services.map.BasemapStyle
import app.parchment.stores.MapSettings
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** The layers the map adds after each style load: the imagery stack under everything, and the library's overlays at their slots. */
data class RuntimeLayers(val imagery: List<RuntimeLayer> = emptyList(), val overlays: List<RuntimeLayer> = emptyList())

/** A built style, the layer groups its toggles switch, the style layer each overlay template draws as, and the layers added to it. */
class MapStyleSource(
    val canvas: MapCanvasStyle,
    val layerGroups: LayerGroups,
    val overlayLayerIds: Map<String, String>,
    val runtimeLayers: RuntimeLayers,
    val portolan: PortolanLayers? = null,
)

/** A loaded basemap style with the day/night overlay in it, and what overlays added at runtime anchor to. */
private class BuiltStyle(
    val canvas: MapCanvasStyle,
    val style: BasemapStyle,
    val anchors: Map<String, String>,
    val sourceIds: Set<String>,
)

/**
 * The exported web style for the settings, theme, basemap and server, refreshed on every return to the app, with the
 * imagery and the library's overlays to add once it loads. Rebuilt when [decks] changes, since the detail tiles ask
 * for the decks before the style loads, and when Day & night is drawn or not, since its image source is part of the
 * style. Other overlays and the imagery change without a rebuild, and [layerVisibility] shows and hides them.
 */
@Composable
fun rememberMapStyleSource(
    settings: MapSettings,
    dark: Boolean,
    basemap: Basemap,
    imagery: List<ImagerySource>,
    library: LayerLibrary,
    decks: Boolean,
): MapStyleSource? {
    val container = LocalAppContainer.current
    val service = container.basemapStyleService
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val variant = settings.variant(dark, basemap)
    val overlayIds = library.overlayLayers().map { it.id }
    val custom = library.customOverlays().map { it.id to it.configuration!! }
    val dayNightDrawn = DAYNIGHT_TEMPLATE_ID in overlayIds
    val currentLibrary by rememberUpdatedState(library)
    var built by remember { mutableStateOf<BuiltStyle?>(null) }

    LaunchedEffect(variant, server, settings.mapProjection, decks, dayNightDrawn) {
        val style = service.load(variant, server, settings.mapProjection, decks)
        container.layerAppearanceStore.useCatalog(style.controls.layerAppearances)
        container.mapTimeStore.useTemporalLayers(style.controls.temporalLayers)

        val globe = settings.mapProjection == MapProjection.Globe
        val dayNightAt = container.mapTimeStore.time.value.toInstant().toEpochMilli().takeIf { dayNightDrawn }
        val dayNightVisible = currentLibrary.layer(DAYNIGHT_TEMPLATE_ID)?.visible == true
        built = withContext(Dispatchers.Default) {
            val parsed = Json.parseToJsonElement(style.json).jsonObject
            val dayNight = dayNightAt?.let { at -> dayNightOverlay(withContext(Dispatchers.IO) { container.dayNightImages.write(at) }, globe) }
            val json = withOverlays(parsed, listOfNotNull(dayNight), visible = { dayNightVisible })
            BuiltStyle(
                canvas = canvasStyle(style, variant, globe, json.toString(), dayNightAt),
                style = style,
                anchors = slotAnchors(parsed),
                sourceIds = (parsed["sources"] as? JsonObject)?.keys.orEmpty(),
            )
        }
    }

    var overlays by remember { mutableStateOf<Pair<BuiltStyle, List<Pair<String, RuntimeLayer>>>?>(null) }
    LaunchedEffect(built, overlayIds, custom, server) {
        val built = built ?: return@LaunchedEffect
        overlays = built to withContext(Dispatchers.Default) {
            val configurations = overlayIds.filter { it != DAYNIGHT_TEMPLATE_ID }
                .mapNotNull { id -> built.style.overlays[id]?.let { id to resolveOverlay(it, server) } } +
                custom.map { (id, configuration) -> id to resolveOverlay(configuration, server) }
            val layers = runtimeOverlays(configurations.map { it.second }, built.anchors, built.sourceIds).associateBy { it.id }
            configurations.mapNotNull { (templateId, configuration) -> overlayLayerId(configuration)?.let(layers::get)?.let { templateId to it } }
        }
    }

    val scope = rememberCoroutineScope()
    val currentVariant by rememberUpdatedState(variant)
    val currentServer by rememberUpdatedState(server)
    LifecycleStartEffect(service) {
        scope.launch { service.refresh(currentVariant, currentServer) }
        onStopOrDispose {}
    }

    val current = built ?: return null
    val drawn = overlays?.takeIf { it.first === current }?.second.orEmpty()
    val imageryLayers = remember(basemap, imagery) { if (basemap == Basemap.Standard) emptyList() else imageryLayers(imagery) }
    val runtimeLayers = remember(drawn, imageryLayers) { RuntimeLayers(imageryLayers, drawn.map { it.second }) }
    return remember(current, runtimeLayers) {
        val dayNightLayer = if (current.canvas.dayNightDrawnAt != null) mapOf(DAYNIGHT_TEMPLATE_ID to DAYNIGHT_LAYER_ID) else emptyMap()
        MapStyleSource(
            canvas = current.canvas,
            layerGroups = current.style.layerGroups,
            overlayLayerIds = dayNightLayer + drawn.associate { (templateId, layer) -> templateId to layer.id },
            runtimeLayers = runtimeLayers,
            portolan = current.style.portolan,
        )
    }
}

/** The canvas style for a loaded basemap, drawn from [json] when overlays were added to the basemap's own. */
fun canvasStyle(style: BasemapStyle, variant: MapStyleVariant, globe: Boolean = false, json: String = style.json, dayNightDrawnAt: Long? = null) =
    MapCanvasStyle(
        json,
        style.controls,
        style.fogColor,
        hdRoads = variant.hdRoads,
        deckPieces = style.deckPieces,
        standard = variant.basemap == Basemap.Standard,
        dayNightDrawnAt = dayNightDrawnAt,
        clickableLayers = style.layerGroups.clickable["poi"].orEmpty(),
        flavor = variant.flavor,
        mapStyle = variant.mapStyle,
        globe = globe,
    )

private fun resolveOverlay(configuration: JsonObject, server: String): JsonObject =
    Json.parseToJsonElement(resolveOverlayPlaceholders(configuration.toString(), server, LocalDate.now())).jsonObject

/** Whether each style layer the settings and the library switch shows: labels, indoor, basemap groups and overlays. */
fun layerVisibility(source: MapStyleSource, settings: MapSettings, library: LayerLibrary, hidden: String? = null): Map<String, Boolean> =
    basemapLayerVisibility(source.layerGroups, settings, library) +
        source.overlayLayerIds.mapNotNull { (templateId, layerId) -> library.layer(templateId)?.let { layerId to (it.visible && templateId != hidden) } }

/** The settings with the basemap's POI labels stood down, and its transit labels too while [quiet], as guidance keeps it. */
fun MapSettings.quieted(quiet: Boolean, poisStandDown: Boolean = quiet) =
    copy(poiLabels = poiLabels && !poisStandDown, transitLabels = transitLabels && !quiet)

/** Whether each basemap layer the settings and the library's groups switch shows: labels, indoor and basemap groups. */
fun basemapLayerVisibility(groups: LayerGroups, settings: MapSettings, library: LayerLibrary): Map<String, Boolean> =
    groupedLayerVisibility(groups, settings.labels, settings.indoorMaps, basemapGroupVisibility(library))
