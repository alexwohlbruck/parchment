package app.parchment.services.offline

import app.parchment.lib.api.ServerPreset
import app.parchment.lib.layers.LayerLibrary
import app.parchment.lib.layers.overlayLayers
import app.parchment.lib.layers.resolveOverlayPlaceholders
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.lib.offline.LayerOptions
import app.parchment.lib.storage.normalizeServer
import app.parchment.services.map.BasemapStyleService
import app.parchment.types.OfflineLayerOption
import app.parchment.types.OfflineSource
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * The inputs of [LayerOptions.build], read from the app's own state rather than a live map: the style as the map
 * substitutes it, the sources it adds at runtime, the layers, and the font stacks of every map style.
 */
class OfflineMapSources(private val styles: BasemapStyleService, private val bundledFonts: () -> Set<String>) {
    private var fontstackCache: List<String>? = null

    data class Loaded(val options: List<OfflineLayerOption>, val glyphs: String?)

    /** The options for [server], in the light flavour of [variant] (both flavours share their sources) on the standard basemap. */
    suspend fun load(server: String, variant: MapStyleVariant, library: LayerLibrary): Loaded {
        val inputs = inputs(server, variant, library) ?: return Loaded(emptyList(), null)
        return Loaded(LayerOptions.build(inputs), inputs.glyphs)
    }

    suspend fun inputs(server: String, variant: MapStyleVariant, library: LayerLibrary): LayerOptions.Inputs? {
        val light = variant.copy(dark = false, basemap = app.parchment.lib.mapstyle.Basemap.Standard)
        val style = runCatching { styles.load(light, server, MapProjection.Mercator) }.getOrNull() ?: return null
        val flat = Json.parseToJsonElement(style.json).jsonObject
        val styleSources = (flat["sources"] as? JsonObject).orEmpty().mapNotNull { (id, json) -> LayerOptions.StyleSource.parse(json)?.let { id to it } }
            .toMap().toMutableMap()
        val terrain = style.controls.terrain3d
        styleSources[terrain.sourceId] = LayerOptions.StyleSource(
            type = "raster-dem", tiles = terrain.source.tiles, maxzoom = terrain.source.maxzoom.toDouble(),
            tileSize = terrain.source.tileSize.toDouble(), encoding = terrain.source.encoding,
        )
        val today = LocalDate.now()
        val layers = library.overlayLayers().map { layer ->
            val configuration = style.overlays[layer.id]?.let { Json.parseToJsonElement(resolveOverlayPlaceholders(it.toString(), server, today)).jsonObject }
            LayerOptions.MapLayer(layer.id, layer.name, layer.icon, layer.groupId, layer.showInLayerSelector, configuration?.get("source"))
        }
        val groups = library.groups.map { LayerOptions.Group(it.id, it.name, it.icon, it.parentGroupId) }
        return LayerOptions.Inputs(
            styleSources = styleSources,
            glyphs = flat.string("glyphs"),
            sprite = flat.string("sprite"),
            fontstacks = fontstacks(),
            layers = layers,
            groups = groups,
            terrainExtras = terrainExtras(light, server, style.controls),
        )
    }

    /** With 3D terrain the map asks for the detail tiles with the deck pieces and draws the tunnel cuts, so both are saved. */
    private suspend fun terrainExtras(variant: MapStyleVariant, server: String, controls: app.parchment.lib.mapstyle.MapControls): List<OfflineSource> {
        val extras = mutableListOf<OfflineSource>()
        controls.decks?.let { decks ->
            val decked = runCatching { styles.load(variant, server, MapProjection.Mercator, decks = true) }.getOrNull()
            val detail = decked?.let { (Json.parseToJsonElement(it.json).jsonObject["sources"] as? JsonObject)?.get(decks.detailSource) }
            LayerOptions.offlineSource(LayerOptions.StyleSource.parse(detail))?.let(extras::add)
        }
        controls.tunnels?.let { tunnels ->
            LayerOptions.offlineSource(LayerOptions.StyleSource(type = "vector", tiles = listOf(tunnels.tiles), maxzoom = 14.0))?.let(extras::add)
        }
        return extras
    }

    /** Every font stack any map style names, limited to fonts the app bundles, which drops label lists that look like stacks. */
    suspend fun fontstacks(): List<String> {
        fontstackCache?.let { return it }
        val fonts = bundledFonts()
        val stacks = mutableListOf<String>()
        for (text in styles.allStyleTexts()) {
            val layers = (runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()?.get("layers") as? JsonArray).orEmpty()
            for (stack in LayerOptions.fontstacks(layers)) {
                if (stack !in stacks && stack.split(',').all { it in fonts }) stacks += stack
            }
        }
        return stacks.also { fontstackCache = it }
    }

    /** The origins the app bundles assets from, whose sources no area saves. */
    val bundledOrigins: List<String> get() = ServerPreset.entries.map { normalizeServer(it.webOrigin) }.distinct()

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
