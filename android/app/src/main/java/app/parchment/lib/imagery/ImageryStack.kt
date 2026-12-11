package app.parchment.lib.imagery

import app.parchment.lib.layers.Layer
import app.parchment.lib.layers.LayerType
import app.parchment.lib.layers.RuntimeLayer
import app.parchment.lib.mapstyle.Basemap
import app.parchment.types.PermissionId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The satellite basemap's sources when the user hasn't chosen any, top first. */
val DEFAULT_IMAGERY_STACK = listOf("default:imagery-usgs-naip", "default:imagery-esri")

private const val PREFIX = "imagery:"
private const val THREE_D_TILES = "3d-tiles"

/** Zoom the 3D tiles are drawn from; below it the rasters show instead (`PHOTOREALISTIC_MIN_ZOOM`). */
const val PHOTOREALISTIC_MIN_ZOOM = 12.0

/** Whether the engine draws 3D tiles (the fork's `mesh-3d` layer). */
const val ENGINE_DRAWS_MESH = true

/** One source of the stack: a raster with the template's paint, or 3D tiles drawn by the engine's `mesh-3d` layer. */
data class ImagerySource(val id: String, val source: JsonObject, val paint: JsonObject?, val kind: Kind = Kind.Raster) {
    enum class Kind { Raster, Tiles3D }
}

private fun sourceType(layer: Layer) = (layer.configuration?.get("source") as? JsonObject)?.get("type")?.jsonPrimitive?.content

fun isImageryLayer(layer: Layer) = layer.type == LayerType.IMAGERY && sourceType(layer) in setOf("raster", THREE_D_TILES)

/** The imagery a user may pick; Photorealistic 3D is a premium source. */
fun availableImagery(layers: List<Layer>, photorealistic: Boolean) =
    layers.filter { isImageryLayer(it) && (photorealistic || sourceType(it) != THREE_D_TILES) }

/** Whether the editor offers Photorealistic 3D: the premium permission, where the engine draws it. */
fun canPickPhotorealistic(permissions: Set<String>, engineDrawsMesh: Boolean = ENGINE_DRAWS_MESH) =
    engineDrawsMesh && PermissionId.PREMIUM_PHOTOREALISTIC_3D.id in permissions

/**
 * The stored stack with its shown sources put in [shownOrder]. Stored ids the user can't see (a source
 * they lost access to) keep their slots, so they come back if access does.
 */
fun reorderStack(stored: List<String>, shownOrder: List<String>): List<String> {
    val next = shownOrder.iterator()
    val shown = shownOrder.toSet()
    return stored.map { if (it in shown) next.next() else it }
}

/** The chosen imagery, top first, without any that left the library. */
fun resolveImageryStack(ids: List<String>, layers: List<Layer>): List<ImagerySource> {
    val byId = layers.filter(::isImageryLayer).associateBy { it.id }
    return ids.mapNotNull { id ->
        val layer = byId[id] ?: return@mapNotNull null
        val configuration = layer.configuration!!
        ImagerySource(
            id = layer.id,
            source = JsonObject(configuration["source"]!!.jsonObject - "id"),
            paint = configuration["paint"] as? JsonObject,
            kind = if (sourceType(layer) == THREE_D_TILES) ImagerySource.Kind.Tiles3D else ImagerySource.Kind.Raster,
        )
    }
}

/** The 3D tiles to draw over the rasters: the topmost in the stack, since a mesh hides all below it. */
fun photorealisticSource(stack: List<ImagerySource>) = stack.firstOrNull { it.kind == ImagerySource.Kind.Tiles3D }

/**
 * The stack's layers, bottom first: added in this order under the style's first layer, each raster shows through gaps
 * in those above. 3D tiles draw over them from z12, the rasters still showing wherever the mesh has no tile yet: unlike
 * the web, they aren't capped at z12, since a draped raster with a layer `maxzoom` vanishes under terrain in a pitched view.
 */
fun imageryLayers(stack: List<ImagerySource>): List<RuntimeLayer> {
    val mesh = photorealisticSource(stack)
    val rasters = stack.filter { it.kind == ImagerySource.Kind.Raster }.reversed().map { source ->
        RuntimeLayer(
            layer = buildJsonObject {
                put("id", JsonPrimitive(PREFIX + source.id))
                put("type", JsonPrimitive("raster"))
                put("source", JsonPrimitive(PREFIX + source.id))
                source.paint?.let { put("paint", it) }
            },
            sourceId = PREFIX + source.id,
            source = source.source,
            below = null,
        )
    }
    val meshLayer = mesh?.let { source ->
        RuntimeLayer(
            layer = buildJsonObject {
                put("id", JsonPrimitive(PREFIX + source.id))
                put("type", JsonPrimitive("mesh-3d"))
                put("source", JsonPrimitive(PREFIX + source.id))
                put("minzoom", JsonPrimitive(PHOTOREALISTIC_MIN_ZOOM))
            },
            sourceId = PREFIX + source.id,
            source = source.source,
            below = null,
        )
    }
    return rasters + listOfNotNull(meshLayer)
}

/** The basemap drawn: Hybrid and Aerial need imagery, so with none resolved the map draws Standard, keeping the stored choice. */
fun drawnBasemap(stored: Basemap, stack: List<ImagerySource>) = if (stack.isEmpty()) Basemap.Standard else stored
