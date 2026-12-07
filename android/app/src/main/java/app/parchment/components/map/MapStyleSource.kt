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
import app.parchment.lib.imagery.withImagery
import app.parchment.lib.layers.LayerLibrary
import app.parchment.lib.layers.basemapGroupVisibility
import app.parchment.lib.layers.overlayLayerId
import app.parchment.lib.layers.overlayLayers
import app.parchment.lib.layers.resolveOverlayPlaceholders
import app.parchment.lib.layers.withOverlays
import app.parchment.lib.mapdaynight.DAYNIGHT_TEMPLATE_ID
import app.parchment.lib.mapdaynight.dayNightOverlay
import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.mapstyle.LayerGroups
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.groupedLayerVisibility
import app.parchment.stores.MapSettings
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** A built style, the layer groups its toggles switch, and the style layer each overlay template draws as. */
class MapStyleSource(
    val canvas: MapCanvasStyle,
    val layerGroups: LayerGroups,
    val overlayLayerIds: Map<String, String>,
)

/**
 * The exported web style for the settings, theme, basemap and server, with the imagery under it and the
 * library's overlays in it; refreshed on every return to the app. Rebuilt when [decks] changes, since the
 * detail tiles ask for the decks before the style loads, and when the drawn overlays change, but not when
 * one is shown or hidden: [layerVisibility] does that at runtime.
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
    val currentLibrary by rememberUpdatedState(library)
    var source by remember { mutableStateOf<MapStyleSource?>(null) }

    LaunchedEffect(variant, server, settings.mapProjection, decks, overlayIds, imagery) {
        val style = service.load(variant, server, settings.mapProjection, decks)
        container.layerAppearanceStore.useCatalog(style.controls.layerAppearances)
        container.mapTimeStore.useTemporalLayers(style.controls.temporalLayers)

        val drawn = currentLibrary.overlayLayers()
        val globe = settings.mapProjection == MapProjection.Globe
        val dayNightAt = container.mapTimeStore.time.value.toInstant().toEpochMilli()
            .takeIf { drawn.any { it.id == DAYNIGHT_TEMPLATE_ID } }
        val composed = withContext(Dispatchers.Default) {
            val overlays = drawn.mapNotNull { layer ->
                if (layer.id == DAYNIGHT_TEMPLATE_ID) {
                    layer.id to dayNightOverlay(withContext(Dispatchers.IO) { container.dayNightImages.write(dayNightAt!!) }, globe)
                } else {
                    style.overlays[layer.id]?.let { layer.id to resolveOverlay(it, server) }
                }
            }
            val layerIds = overlays.mapNotNull { (templateId, configuration) -> overlayLayerId(configuration)?.let { templateId to it } }.toMap()
            val visibleLayers = layerIds.filterKeys { currentLibrary.layer(it)?.visible == true }.values.toSet()
            val json = withOverlays(
                withImagery(Json.parseToJsonElement(style.json).jsonObject, if (basemap == Basemap.Standard) emptyList() else imagery),
                overlays.map { it.second },
                visible = { it in visibleLayers },
            )
            json.toString() to layerIds
        }
        source = MapStyleSource(
            canvas = MapCanvasStyle(
                composed.first,
                style.controls,
                style.fogColor,
                hdRoads = variant.hdRoads,
                deckPieces = style.deckPieces,
                standard = basemap == Basemap.Standard,
                dayNightDrawnAt = dayNightAt,
                clickableLayers = style.layerGroups.clickable["poi"].orEmpty(),
                flavor = variant.flavor,
                mapStyle = variant.mapStyle,
                globe = globe,
            ),
            layerGroups = style.layerGroups,
            overlayLayerIds = composed.second,
        )
    }

    val scope = rememberCoroutineScope()
    val currentVariant by rememberUpdatedState(variant)
    val currentServer by rememberUpdatedState(server)
    LifecycleStartEffect(service) {
        scope.launch { service.refresh(currentVariant, currentServer) }
        onStopOrDispose {}
    }
    return source
}

private fun resolveOverlay(configuration: JsonObject, server: String): JsonObject =
    Json.parseToJsonElement(resolveOverlayPlaceholders(configuration.toString(), server, LocalDate.now())).jsonObject

/** Whether each style layer the settings and the library switch shows: labels, indoor, basemap groups and overlays. */
fun layerVisibility(source: MapStyleSource, settings: MapSettings, library: LayerLibrary): Map<String, Boolean> =
    groupedLayerVisibility(source.layerGroups, settings.labels, settings.indoorMaps, basemapGroupVisibility(library)) +
        source.overlayLayerIds.mapNotNull { (templateId, layerId) -> library.layer(templateId)?.let { layerId to it.visible } }
