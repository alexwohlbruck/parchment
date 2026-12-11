package app.parchment.components.map

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import app.parchment.BuildConfig
import app.parchment.LocalAppContainer
import app.parchment.lib.canvas.CanvasLayer
import app.parchment.lib.canvas.Position
import app.parchment.lib.canvas.annotationIconSpecs
import app.parchment.lib.canvas.annotationMarkerSpecs
import app.parchment.lib.canvas.annotationPlateSpecs
import app.parchment.lib.canvas.render.CanvasPerson
import app.parchment.lib.canvas.render.CanvasSources
import app.parchment.lib.canvas.render.DataSignatures
import app.parchment.lib.canvas.render.PlannedLayer
import app.parchment.lib.canvas.render.RenderableCanvas
import app.parchment.lib.canvas.render.SourceSignature
import app.parchment.lib.canvas.render.drawnAnnotations
import app.parchment.lib.canvas.render.planCanvases
import app.parchment.lib.canvas.render.sourceSignature
import app.parchment.lib.canvas.textPlateId
import app.parchment.lib.layers.CollectionStyle
import app.parchment.lib.layers.LayerType
import app.parchment.lib.layers.SavedPlacesVisibility
import app.parchment.lib.layers.buildSavedPlacesGeoJSON
import app.parchment.lib.layers.selectSavedPlaces
import app.parchment.lib.library.routeBody
import app.parchment.lib.mapmarker.markerImageId
import app.parchment.lib.mapstyle.basemapPoiLook
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.android.maps.ImageContent
import org.maplibre.android.maps.ImageStretches
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource

private const val TAG = "CanvasLayers"

/** Canvas renderer keys: the main map's switched-on canvases, the editor's working copy, and a public canvas. */
object CanvasRenderKey {
    const val MAP = "map"
    const val EDITOR = "canvas-editor"
    const val PUBLIC = "public-canvas"
}

/** The app's own live overlays; canvases go under the lowest one present so those stay on top and tappable. */
private val APP_OVERLAY_LAYERS = setOf(
    "bookmarks-circles-internal", "bookmarks-icons-internal", "collection-markers-internal", "collection-labels-internal",
    "recent-places-internal", "search-results-labels-internal", "selected-poi", "context-menu-pin",
    "directions-instructions-internal", "directions-waypoints-internal", "route-detail-line", "route-builder-line-case",
)

/** Layer id → serialised configuration, visibility, and source id → signature: what this renderer has on the style. */
private class Mounted(val style: Style) {
    var layers = LinkedHashMap<String, String>()
    var visible = HashMap<String, Boolean>()
    var sources = HashMap<String, SourceSignature>()
    val signatures = DataSignatures()
}

/**
 * `useCanvasRendering`: draws [MapCanvasState.canvasDrawings] for [key], reconciling each pass against what's mounted so
 * a toggle flips one visibility, new marks replace one source's data, and only a changed shape rebuilds a source.
 */
@Composable
internal fun CanvasLayersEffect(state: MapCanvasState, key: String) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val canvases = state.canvasDrawings[key].orEmpty()
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val points by container.privatePointsStore.points.collectAsStateWithLifecycle()
    val routes by container.routesStore.routes.collectAsStateWithLifecycle()
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val people by container.friendLocationsStore.mapPositions.collectAsStateWithLifecycle()
    val mounted = remember { object { var value: Mounted? = null } }
    val fonts = remember(state.loadedStyle) {
        state.loadedStyle?.style?.json?.let { json -> basemapPoiLook(json)?.layout?.get("text-font")?.let { lenientFonts(it.toString()) } }
    }

    LaunchedEffect(state.loadedStyle, canvases, collections, bookmarks, points, routes, library, people) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val style = loaded.style
        val current = mounted.value?.takeIf { it.style === style } ?: Mounted(style).also { mounted.value = it }
        val dark = loaded.source.flavor == "dark"
        val byId = collections.associateBy { it.id }
        canvases.asSequence().flatMap { it.body.layers }.filter { it.kind == "collection" }.mapNotNull { byId[it.collectionId] }
            .filter { it.isPrivate && !it.locked && it.id !in points }.distinctBy { it.id }
            .forEach { launch { container.privatePointsStore.load(it) } }
        val sources = object : CanvasSources {
            override fun libraryConfiguration(layerId: String): JsonObject? =
                library.layer(layerId)?.takeIf { it.type !in LayerType.NON_OVERLAY }?.configuration

            override fun collectionFeatures(layer: CanvasLayer): JsonObject {
                val id = layer.collectionId.orEmpty()
                val collection = byId[id]
                val style = CollectionStyle(layer.icon ?: collection?.icon, collection?.iconPack, layer.iconColor ?: collection?.iconColor)
                val places = selectSavedPlaces(bookmarks, points, SavedPlacesVisibility(true, setOf(id), frequents = false, uncategorized = false), mapOf(id to style), ::themeColorHex)
                return buildSavedPlacesGeoJSON(places)
            }

            override fun routeGeometry(routeId: String): List<Position>? =
                routes.firstOrNull { it.id == routeId }?.let(::routeBody)?.geometry

            override fun people(layer: CanvasLayer): List<CanvasPerson> {
                container.friendLocationsStore.hydrateOnce()
                return people.values.sortedBy { it.friendHandle }.map { CanvasPerson(it.friendHandle, it.displayName, listOf(it.location.lng, it.location.lat)) }
            }
        }
        val render = planCanvases(key, canvases, sources, dark, ::themeColorHex)
        registerImages(context, style, canvases, render.sources, dark)
        reconcile(current, render.sources, render.layers.map { it.withFonts(fonts) }, render.drawnFrom)
    }
}

/** Symbol layers draw in the basemap's own label fonts; the engine's default stack isn't on the glyph server. */
private fun PlannedLayer.withFonts(fonts: Array<String>?): PlannedLayer {
    if (fonts == null || configuration["type"].let { (it as? JsonPrimitive)?.content } != "symbol") return this
    val layout = configuration["layout"] as? JsonObject ?: JsonObject(emptyMap())
    if ("text-field" !in layout || "text-font" in layout) return this
    val withFont = JsonObject(layout + ("text-font" to JsonArray(fonts.map(::JsonPrimitive))))
    return copy(configuration = JsonObject(configuration + ("layout" to withFont)))
}

private fun registerImages(context: android.content.Context, style: Style, canvases: List<RenderableCanvas>, sources: Map<String, JsonObject>, dark: Boolean) {
    val renderer = MarkerRenderer(context)
    val contrast = if (dark) "#0D0D0D" else "#FFFFFF"
    val marks = drawnAnnotations(canvases)
    val glyphs = annotationIconSpecs(marks).map { "lucide" to it }.toMutableSet()
    for (source in sources.values) {
        val features = ((source["data"] as? JsonObject)?.get("features") as? JsonArray).orEmpty()
        for (feature in features) {
            val properties = (feature as? JsonObject)?.get("properties") as? JsonObject ?: continue
            if (properties.containsKey("tool")) continue
            val icon = (properties["icon"] as? JsonPrimitive)?.content ?: continue
            val pack = (properties["iconPack"] as? JsonPrimitive)?.content ?: continue
            glyphs += pack to icon
        }
    }
    for ((pack, icon) in glyphs) {
        val id = "bm-$pack-$icon"
        if (style.getImage(id) == null) style.addImage(id, renderer.glyph(pack, icon, contrast))
    }
    for (spec in annotationMarkerSpecs(marks, ::themeColorHex, dark)) {
        val id = markerImageId(spec)
        if (style.getImage(id) == null) style.addImage(id, renderer.marker(spec))
    }
    for (plate in annotationPlateSpecs(marks, ::themeColorHex, dark)) {
        val id = textPlateId(plate)
        if (style.getImage(id) != null) continue
        val bitmap = renderer.textPlate(plate.fill, plate.border)
        val edge = (7f / 24f) * bitmap.width
        val far = bitmap.width - edge
        style.addImage(id, bitmap, false, listOf(ImageStretches(edge, far)), listOf(ImageStretches(edge, far)), ImageContent(edge, edge, far, far))
    }
}

private fun anchorFor(style: Style, ours: Set<String>): String? =
    style.layers.firstOrNull { it.id in APP_OVERLAY_LAYERS && it.id !in ours }?.id

private fun JsonObject.typeAndSource() = listOf(this["type"], this["source"], this["source-layer"]).joinToString("|")

private fun reconcile(mounted: Mounted, sources: Map<String, JsonObject>, ordered: List<PlannedLayer>, drawnFrom: Map<String, List<String>>) {
    val style = mounted.style
    val nextSources = sources.mapValues { (_, spec) -> sourceSignature(spec, mounted.signatures::of) }
    mounted.signatures.endPass()
    val nextLayers = LinkedHashMap<String, String>().apply { ordered.forEach { put(it.id, it.configuration.toString()) } }
    val rebuilding = mutableSetOf<String>()
    val updating = mutableMapOf<String, JsonObject>()
    for ((id, signature) in nextSources) {
        val previous = mounted.sources[id]
        if (previous?.shape == signature.shape) {
            if (previous.data != signature.data) updating[id] = sources.getValue(id)
            continue
        }
        rebuilding += id
    }
    fun onRebuilt(layerId: String) = drawnFrom[layerId].orEmpty().any { it in rebuilding }

    for (id in mounted.layers.keys.toList()) {
        if (id !in nextLayers || onRebuilt(id)) {
            style.removeLayer(id)
            mounted.layers.remove(id)
        }
    }
    for (id in mounted.sources.keys) if (id !in nextSources || id in rebuilding) style.removeSource(id)
    for (id in rebuilding) report("source $id", style.addSourceFromJson(id, sources.getValue(id).toString()).error)
    for ((id, spec) in updating) {
        val data = spec["data"]
        val source = style.getSourceAs<GeoJsonSource>(id) ?: continue
        if (data is JsonPrimitive && data.isString) source.setUri(data.content) else source.setGeoJson(data.toString())
    }

    val previous = ordered.associate { it.id to mounted.layers[it.id] }
    val patched = mutableSetOf<String>()
    for (layer in ordered) {
        val before = previous[layer.id] ?: continue
        val now = nextLayers.getValue(layer.id)
        if (before == now) continue
        val old = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(before) as JsonObject }.getOrNull()
        val sameShape = old != null && old.typeAndSource() == layer.configuration.typeAndSource() && keysCovered(old, layer.configuration)
        if (sameShape && style.setLayerPropertiesFromJson(layer.id, layer.configuration.toString()) == null) patched += layer.id
    }

    val inStyle = mounted.layers.keys.toList()
    var held = 0
    var from = ordered.size
    for ((index, layer) in ordered.withIndex()) {
        val unchanged = previous[layer.id] == nextLayers[layer.id] || layer.id in patched
        if (unchanged && inStyle.getOrNull(held) == layer.id) {
            held++
            continue
        }
        from = index
        break
    }
    val ours = nextLayers.keys
    val anchor = anchorFor(style, ours)
    for ((index, layer) in ordered.withIndex()) {
        if (index < from) {
            if (mounted.visible[layer.id] != layer.visible) setVisible(style, layer.id, layer.visible)
            continue
        }
        if (style.getLayer(layer.id) != null) style.removeLayer(layer.id)
        val json = layer.configuration.withVisibility(layer.visible)
        report("layer ${layer.id}", style.addLayerFromJson(json.toString(), anchor).error)
    }
    mounted.layers = nextLayers
    mounted.visible = HashMap(ordered.associate { it.id to it.visible })
    mounted.sources = HashMap(nextSources)
}

/** `setLayerPropertiesFromJson` merges, so a property dropped from paint or layout needs a rebuild instead. */
private fun keysCovered(old: JsonObject, next: JsonObject): Boolean = listOf("paint", "layout").all { group ->
    val before = (old[group] as? JsonObject)?.keys.orEmpty()
    val after = (next[group] as? JsonObject)?.keys.orEmpty()
    after.containsAll(before)
} && (old["filter"] == null || next["filter"] != null)

private fun JsonObject.withVisibility(visible: Boolean): JsonObject {
    val layout = (this["layout"] as? JsonObject).orEmpty() + ("visibility" to JsonPrimitive(if (visible) "visible" else "none"))
    return JsonObject(this + ("layout" to JsonObject(layout)))
}

private fun setVisible(style: Style, id: String, visible: Boolean) {
    style.getLayer(id)?.setProperties(PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE))
}

/** A failure in JSON the planners wrote is a bug and fails a debug build; one in a user's own style layer is only logged. */
private fun report(what: String, error: String?) {
    if (error == null) return
    Log.e(TAG, "Couldn't add $what: $error")
    check(!BuildConfig.DEBUG || "-annotations:" !in what) { "Couldn't add $what: $error" }
}
