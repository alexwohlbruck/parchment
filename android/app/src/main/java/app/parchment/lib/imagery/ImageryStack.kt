package app.parchment.lib.imagery

import app.parchment.lib.layers.Layer
import app.parchment.lib.layers.LayerType
import app.parchment.lib.layers.RuntimeLayer
import app.parchment.lib.mapstyle.Basemap
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The satellite basemap's sources when the user hasn't chosen any, top first. */
val DEFAULT_IMAGERY_STACK = listOf("default:imagery-usgs-naip", "default:imagery-esri")

private const val PREFIX = "imagery:"
private const val THREE_D_TILES = "3d-tiles"

/** One raster source of the stack, with the template's paint. */
data class ImagerySource(val id: String, val source: JsonObject, val paint: JsonObject?)

private fun sourceType(layer: Layer) = (layer.configuration?.get("source") as? JsonObject)?.get("type")?.jsonPrimitive?.content

fun isImageryLayer(layer: Layer) = layer.type == LayerType.IMAGERY && sourceType(layer) in setOf("raster", THREE_D_TILES)

/** The imagery a user may pick; Photorealistic 3D is a premium source. */
fun availableImagery(layers: List<Layer>, photorealistic: Boolean) =
    layers.filter { isImageryLayer(it) && (photorealistic || sourceType(it) != THREE_D_TILES) }

/** The chosen rasters, top first, without any that left the library. 3D tiles aren't drawn by the apps. */
fun resolveImageryStack(ids: List<String>, layers: List<Layer>): List<ImagerySource> {
    val byId = layers.filter(::isImageryLayer).associateBy { it.id }
    return ids.mapNotNull { id ->
        val layer = byId[id]?.takeIf { sourceType(it) == "raster" } ?: return@mapNotNull null
        val configuration = layer.configuration!!
        ImagerySource(
            id = layer.id,
            source = JsonObject(configuration["source"]!!.jsonObject - "id"),
            paint = configuration["paint"] as? JsonObject,
        )
    }
}

/** The stack's rasters, bottom first: added in this order under the style's first layer, each shows through gaps in those above. */
fun imageryLayers(stack: List<ImagerySource>): List<RuntimeLayer> = stack.reversed().map { source ->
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

/** The basemap drawn: Hybrid and Aerial need imagery, so with none resolved the map draws Standard, keeping the stored choice. */
fun drawnBasemap(stored: Basemap, stack: List<ImagerySource>) = if (stack.isEmpty()) Basemap.Standard else stored
