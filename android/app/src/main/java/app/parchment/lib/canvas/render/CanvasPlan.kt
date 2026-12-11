package app.parchment.lib.canvas.render

import app.parchment.lib.canvas.CanvasAnnotation
import app.parchment.lib.canvas.CanvasBody
import app.parchment.lib.canvas.CanvasLayer
import app.parchment.lib.canvas.Position
import app.parchment.lib.canvas.StackAnnotation
import app.parchment.lib.canvas.StackLayer
import app.parchment.lib.canvas.canvasStack
import app.parchment.lib.canvas.datastyle.presetLayers
import app.parchment.lib.canvas.datastyle.presetSource
import app.parchment.lib.canvas.feature
import app.parchment.lib.canvas.geometry
import app.parchment.lib.canvas.positionsJson
import app.parchment.lib.canvas.stackDrawOrder
import app.parchment.lib.friends.peopleColorName
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The planning half of the web's composables/canvas/useCanvasRendering.ts: pure, so its cases test without a map.

/** A canvas to draw, with the mark selected (haloed) and the one being reshaped (held out for the overlay). */
data class RenderableCanvas(val id: String, val body: CanvasBody, val selectedAnnotationId: String? = null, val suppressedAnnotationId: String? = null)

/** What a canvas borrows from elsewhere in the app. */
interface CanvasSources {
    /** A library layer's configuration, or null when it's gone or isn't a style overlay. */
    fun libraryConfiguration(layerId: String): JsonObject?

    /** A collection layer's places as the saved-places GeoJSON. */
    fun collectionFeatures(layer: CanvasLayer): JsonObject

    /** A route's geometry once its body has decrypted. */
    fun routeGeometry(routeId: String): List<Position>?

    /** Friends sharing their location with the user, for a People layer. */
    fun people(layer: CanvasLayer): List<CanvasPerson> = emptyList()
}

/** One friend's position as a People layer draws it (22b). */
data class CanvasPerson(val handle: String, val name: String, val position: Position)

private fun peopleLayers(source: String) = listOf(
    "-halo" to obj("type" to "circle", "source" to source, "paint" to mapOf("circle-color" to listOf("get", "color"), "circle-radius" to 11, "circle-opacity" to 0.25)),
    "-dot" to obj(
        "type" to "circle", "source" to source,
        "paint" to mapOf("circle-color" to listOf("get", "color"), "circle-radius" to 6, "circle-stroke-color" to "#ffffff", "circle-stroke-width" to 2),
    ),
    "-label" to obj(
        "type" to "symbol", "source" to source,
        "layout" to mapOf("text-field" to listOf("get", "name"), "text-size" to 12, "text-anchor" to "top", "text-offset" to listOf(0, 1), "text-optional" to true),
        "paint" to mapOf("text-color" to "#111827", "text-halo-color" to "#ffffff", "text-halo-width" to 1.2),
    ),
)

/** Everything one pass wants on the map, bottom first. */
data class CanvasRender(val sources: Map<String, JsonObject>, val layers: List<PlannedLayer>, val drawnFrom: Map<String, List<String>>)

private fun glyphSize(radius: Double) = ((radius * 2 * MARKER_GLYPH_RATIO / MARKER_IMAGE_SIZE) * 1000).roundToInt() / 1000.0

private fun collectionCircles(source: String, isDark: Boolean) = obj(
    "type" to "circle", "source" to source, "minzoom" to 10,
    "paint" to mapOf(
        "circle-color" to listOf("get", "iconColor"),
        "circle-radius" to listOf("interpolate", listOf("linear"), listOf("zoom"), 10.5, 1, 13.5, 2.5, 14, 6, 15, MARKER_PLATE_SIZE / 2),
        "circle-stroke-width" to listOf("interpolate", listOf("linear"), listOf("zoom"), 13.5, 0.5, 15, 1.5),
        "circle-opacity" to listOf("interpolate", listOf("linear"), listOf("zoom"), 10, 0, 10.5, 1),
        "circle-stroke-opacity" to listOf("interpolate", listOf("linear"), listOf("zoom"), 10, 0, 10.5, 1),
        "circle-stroke-color" to markerContrast(isDark),
        "circle-pitch-alignment" to "viewport",
        "circle-pitch-scale" to "viewport",
    ),
)

private fun collectionIcons(source: String) = obj(
    "type" to "symbol", "source" to source, "minzoom" to 13.5,
    "layout" to mapOf(
        "icon-pitch-alignment" to "viewport", "icon-rotation-alignment" to "viewport", "icon-allow-overlap" to true, "icon-ignore-placement" to true,
        "icon-image" to listOf("concat", "bm-", listOf("get", "iconPack"), "-", listOf("get", "icon")),
        "icon-size" to listOf("interpolate", listOf("linear"), listOf("zoom"), 13.5, glyphSize(2.5), 14, glyphSize(6.0), 15, glyphSize(MARKER_PLATE_SIZE / 2)),
    ),
    "paint" to mapOf("icon-opacity" to listOf("interpolate", listOf("linear"), listOf("zoom"), 13.5, 0, 14, 1)),
)

private fun lineLayer(source: String, color: String, width: Number, opacity: Number? = null) = obj(
    "type" to "line", "source" to source,
    "layout" to mapOf("line-cap" to "round", "line-join" to "round"),
    "paint" to mapOf("line-color" to color, "line-width" to width) + (opacity?.let { mapOf("line-opacity" to it) } ?: emptyMap()),
)

/** What one canvas layer resolves to. */
fun planLayer(key: String, canvasId: String, layer: CanvasLayer, sources: CanvasSources, isDark: Boolean, resolveColor: (String) -> String): LayerPlan {
    val layerId = scopedId(key, canvasId, layer.id)
    val sourceId = scopedId(key, canvasId, layer.id, "-source")
    fun scoped(suffix: String) = scopedId(key, canvasId, layer.id, suffix)
    when (layer.kind) {
        "style", "library" -> {
            val configuration = (if (layer.kind == "style") layer.configuration else layer.layerId?.let(sources::libraryConfiguration)) ?: return EMPTY_PLAN
            val spec = configuration["source"]
            if (spec is JsonObject) {
                return LayerPlan(mapOf(sourceId to JsonObject(spec - "id")), listOf(toLayer(layerId, JsonObject(configuration + ("source" to JsonPrimitive(sourceId))), layer.visible)))
            }
            return LayerPlan(emptyMap(), listOf(toLayer(layerId, configuration, layer.visible)))
        }
        "data" -> {
            val data = layer.url?.let(::JsonPrimitive) ?: layer.data ?: app.parchment.lib.canvas.featureCollection(emptyList())
            val source = JsonObject(mapOf("type" to JsonPrimitive("geojson"), "data" to data) + presetSource(layer.render, layer.style))
            return LayerPlan(
                mapOf(sourceId to source),
                presetLayers(layer.render, sourceId, layer.style, resolveColor).map { toLayer(scoped(it.suffix), it.configuration, layer.visible) },
            )
        }
        "route" -> {
            val geometry = layer.routeId?.let(sources::routeGeometry)?.takeIf { it.isNotEmpty() } ?: return EMPTY_PLAN
            val line = feature(geometry("LineString", positionsJson(geometry)), emptyMap())
            return LayerPlan(
                mapOf(sourceId to obj("type" to "geojson", "data" to line)),
                listOf(
                    toLayer(scoped("-case"), lineLayer(sourceId, "#ffffff", 8, 0.8), layer.visible),
                    toLayer(scoped("-line"), lineLayer(sourceId, layer.color ?: "#2563eb", 4), layer.visible),
                ),
            )
        }
        "collection" -> {
            return LayerPlan(
                mapOf(sourceId to obj("type" to "geojson", "data" to sources.collectionFeatures(layer))),
                listOf(
                    toLayer(scoped("-circles"), collectionCircles(sourceId, isDark), layer.visible),
                    toLayer(scoped("-icons"), collectionIcons(sourceId), layer.visible),
                ),
            )
        }
        "people" -> {
            val wanted = (layer.json["friendHandles"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.lowercase() }.orEmpty()
            val people = sources.people(layer).filter { wanted.isEmpty() || it.handle.lowercase() in wanted }.takeIf { it.isNotEmpty() } ?: return EMPTY_PLAN
            val features = people.map { person ->
                feature(geometry("Point", positionsJson(listOf(person.position)).first()), mapOf("handle" to JsonPrimitive(person.handle), "name" to JsonPrimitive(person.name), "color" to JsonPrimitive(resolveColor(peopleColorName(person.handle)))))
            }
            return LayerPlan(
                mapOf(sourceId to obj("type" to "geojson", "data" to app.parchment.lib.canvas.featureCollection(features))),
                peopleLayers(sourceId).map { (suffix, configuration) -> toLayer(scoped(suffix), configuration, layer.visible) },
            )
        }
        else -> return EMPTY_PLAN
    }
}

/**
 * Every canvas bottom first. Consecutive marks share one run, named after the mark at its bottom before hidden or
 * reshaped marks are dropped, so hiding one never renames the run.
 */
fun planCanvases(
    key: String,
    canvases: List<RenderableCanvas>,
    sources: CanvasSources,
    isDark: Boolean,
    resolveColor: (String) -> String,
): CanvasRender {
    val allSources = linkedMapOf<String, JsonObject>()
    val layers = mutableListOf<PlannedLayer>()
    val drawnFrom = mutableMapOf<String, List<String>>()
    fun collect(plan: LayerPlan, visible: Boolean) {
        allSources.putAll(plan.sources)
        for (layer in plan.layers) {
            layers += layer.copy(visible = visible && layer.visible)
            drawnFrom[layer.id] = plan.sources.keys.toList()
        }
    }
    for (canvas in canvases) {
        var run = mutableListOf<Pair<CanvasAnnotation, Boolean>>()
        fun flush() {
            if (run.isEmpty()) return
            val scope = "annotations:${run[0].first.id}"
            val marks = run.filter { it.second && it.first.id != canvas.suppressedAnnotationId }.map { it.first }
            if (marks.isNotEmpty()) {
                val plan = annotationRunPlan(
                    marks, scopedId(key, canvas.id, scope, "-source"), { suffix -> scopedId(key, canvas.id, scope, suffix) },
                    canvas.selectedAnnotationId, isDark, resolveColor,
                )
                collect(plan, true)
            }
            run = mutableListOf()
        }
        for ((item, visible) in stackDrawOrder(canvasStack(canvas.body))) {
            when (item) {
                is StackAnnotation -> run += item.annotation to visible
                is StackLayer -> {
                    flush()
                    collect(planLayer(key, canvas.id, item.layer, sources, isDark, resolveColor), visible)
                }
            }
        }
        flush()
    }
    return CanvasRender(allSources, layers, drawnFrom)
}

/** The marks a pass draws, for registering their images first. */
fun drawnAnnotations(canvases: List<RenderableCanvas>): List<CanvasAnnotation> = canvases.flatMap { canvas ->
    stackDrawOrder(canvasStack(canvas.body)).mapNotNull { (item, visible) -> (item as? StackAnnotation)?.annotation?.takeIf { visible && it.id != canvas.suppressedAnnotationId } }
}
