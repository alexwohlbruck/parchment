package app.parchment.components.map.portolan

import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.services.transit.PortolanService
import app.parchment.lib.transit.PortolanIndexEntry
import app.parchment.lib.transit.portolan.MERGED_TIERS
import app.parchment.lib.transit.portolan.MergedTier
import app.parchment.lib.transit.portolan.PortolanLayers
import app.parchment.lib.transit.portolan.ServiceHour
import app.parchment.lib.transit.portolan.SymbolDedup
import app.parchment.lib.transit.portolan.SymbolProps
import app.parchment.lib.transit.portolan.Viewport
import app.parchment.lib.transit.portolan.actsFilter
import app.parchment.lib.transit.portolan.classFilter
import app.parchment.lib.transit.portolan.composeFilter
import app.parchment.lib.transit.portolan.estRows
import app.parchment.lib.transit.portolan.modeStyle
import app.parchment.lib.transit.portolan.occludedOpacity
import app.parchment.lib.transit.portolan.perFeedRegions
import app.parchment.lib.transit.portolan.planMounts
import app.parchment.lib.transit.portolan.pyramidTiles
import app.parchment.lib.transit.portolan.shownSymbols
import app.parchment.lib.transit.portolan.stopTargetPath
import com.google.gson.JsonElement as GsonElement
import com.google.gson.JsonPrimitive as GsonPrimitive
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

// The web's portolan-transit.service.ts for the whole network (15e): mounting, ribbons, ghosts, station symbols,
// filters, theme and station taps. Isolation and trip legs are 15g; bullets on the ribbons are 15f.

/** What the network is filtered to: the classes switched off and the hour judged, or null for every service; bullets fade by [fadeAt]. */
data class NetworkFilters(val classesOff: Set<String>, val at: ServiceHour?, val fadeAt: ServiceHour? = at)

private const val TAP_BOX_DP = 44f
private val SYMBOL_LAYERS = arrayOf("stations", "markers")
/** Re-reads after a move settles while tiles arrive, since the map has no public "tiles changed" signal: until the read is unchanged twice. */
private const val SETTLE_MS = 150L
private const val REREAD_MS = 1000L
private const val MAX_REREADS = 12

/** Region and tier answers, kept for the session as the web's client service keeps them. */
private class NetworkCatalog {
    var regions: List<PortolanIndexEntry>? = null
    var merged: List<Pair<MergedTier, JsonObject?>>? = null
    val feedStyles = mutableMapOf<String, JsonObject?>()
}

/** One style's mounted network: what was added, so a filter change or teardown touches only that. */
private class MountedNetwork(val style: Style, val layers: PortolanLayers) {
    val mounted = linkedSetOf<String>()
    /** Each ribbon layer's own filter, recorded at creation, so live clauses recombine losslessly. */
    val structural = mutableMapOf<String, JsonElement?>()
    val rampLayers = mutableListOf<String>()
    val poiFilters = mutableMapOf<String, Expression?>()
    var fingerprint = 0
}

/**
 * Draws Portolan's network while [enabled]: the feeds in view as ribbons (solid under the 3D buildings, a ghost
 * over them), one station source with markers, names and bullet strips, and the basemap's own transit stops
 * filtered out. A station tap calls [onStation] with its place path.
 */
@Composable
fun TransitNetworkEffect(
    state: MapCanvasState,
    layers: PortolanLayers?,
    enabled: Boolean,
    filters: NetworkFilters,
    onStation: (String) -> Unit,
) {
    val container = LocalAppContainer.current
    val service = remember(container) { PortolanService(container.api) }
    val catalog = remember(service) { NetworkCatalog() }
    val images = remember { PortolanImages() }
    val rows: (String) -> Int = remember {
        val measure = Paint().apply { typeface = Typeface.create(Typeface.DEFAULT, 600, false); textSize = 100f }
        val rowsOf: (String) -> Int = { name -> estRows(name) { measure.measureText(it).toDouble() } }
        rowsOf
    }
    val currentFilters by rememberUpdatedState(filters)
    val currentOnStation by rememberUpdatedState(onStation)
    val density = LocalDensity.current.density
    val loaded = state.loadedStyle
    val network = remember(loaded, layers, enabled) {
        val style = loaded?.style
        if (style == null || layers == null || !enabled || !style.isFullyLoaded) null else MountedNetwork(style, layers)
    }

    DisposableEffect(network) {
        val net = network ?: return@DisposableEffect onDispose {}
        net.addStations()
        net.hideTransitPois()
        onDispose { if (net.style.isFullyLoaded) net.teardown() }
    }

    LaunchedEffect(network, state.cameraIdles) {
        val net = network ?: return@LaunchedEffect
        val map = state.map ?: return@LaunchedEffect
        delay(SETTLE_MS)
        val regions = catalog.regions ?: service.regions().also { catalog.regions = it }
        val merged = catalog.merged ?: coroutineScope { MERGED_TIERS.map { async { service.mergedTier(it) } }.awaitAll() }
            .filterNotNull().also { catalog.merged = it }
        if (!net.style.isFullyLoaded) return@LaunchedEffect
        var changed = false
        for ((tier, style) in merged) changed = net.mount(tier.tier, pyramidTiles(service.proxyBase, tier.tier, tier.version), tier.maxzoom, tier.bounds, style) || changed
        val bounds = map.projection.visibleRegion.latLngBounds
        val view = Viewport(bounds.longitudeWest, bounds.latitudeSouth, bounds.longitudeEast, bounds.latitudeNorth)
        val plan = planMounts(perFeedRegions(regions, merged.map { it.first }), view, net.mounted.filter { it !in MERGED_TIERS }.toSet())
        plan.drop.forEach(net::unmount)
        for (region in plan.want.filter { it.feed !in net.mounted }) {
            val style = catalog.feedStyles.getOrPut(region.feed) { service.feedStyle(region.feed) }
            if (!net.style.isFullyLoaded) return@LaunchedEffect
            changed = net.mount(region.feed, pyramidTiles(service.proxyBase, region.feed), region.maxzoom.takeIf { it > 0 } ?: 15, region.bounds, style) || changed
        }
        if (changed) net.applyFilters(currentFilters)
        var unchanged = 0
        repeat(MAX_REREADS) {
            if (!net.style.isFullyLoaded || state.isMoving) return@LaunchedEffect
            val changedRead = net.hydrate(currentFilters, images, rows)
            unchanged = if (changedRead || net.fingerprint == 0) 0 else unchanged + 1
            if (unchanged >= 2) return@LaunchedEffect
            delay(REREAD_MS)
        }
    }

    LaunchedEffect(network, filters) {
        val net = network ?: return@LaunchedEffect
        net.applyFilters(filters)
        net.fingerprint = 0
        net.hydrate(filters, images, rows)
    }

    DisposableEffect(network, state.map) {
        val net = network
        val map = state.map
        if (net == null || map == null) return@DisposableEffect onDispose {}
        val tap: (PointF) -> Boolean = { at ->
            val path = net.stationAt(map, at, TAP_BOX_DP * density)
            path?.let(currentOnStation)
            path != null
        }
        state.onPriorityTap = tap
        onDispose { if (state.onPriorityTap === tap) state.onPriorityTap = null }
    }
}

private fun MountedNetwork.addStations() {
    if (style.getSource(layers.stationSource) == null) style.addSource(GeoJsonSource(layers.stationSource, FeatureCollection.fromFeatures(emptyList())))
    for (spec in layers.symbols()) {
        val id = (spec["id"] as JsonPrimitive).content
        if (style.getLayer(id) == null) report(id, style.addLayerFromJson(spec.toString(), null).error)
    }
}

/** While the network draws the stops, the basemap's own transit POIs stand down (`setBasemapTransitPoisVisible`). */
private fun MountedNetwork.hideTransitPois() {
    val hide = layers.hideTransitPoi ?: return
    val clause = Expression.Converter.convert(hide.toString())
    for (id in layers.transitPoiLayers) {
        val layer = style.getLayer(id) as? SymbolLayer ?: continue
        val own = layer.filter
        poiFilters[id] = own
        layer.setFilter(if (own == null) clause else Expression.all(own, clause))
    }
}

private fun MountedNetwork.teardown() {
    for ((id, own) in poiFilters) (style.getLayer(id) as? SymbolLayer)?.let { if (own == null) it.setFilter(Expression.literal(true)) else it.setFilter(own) }
    mounted.toList().forEach(::unmount)
    for (spec in layers.symbols()) style.removeLayer((spec["id"] as JsonPrimitive).content)
    style.removeSource(layers.stationSource)
}

/** `mountPyramid`: the feed's vector source and ribbons; false when it was already on the map. */
private fun MountedNetwork.mount(feed: String, tiles: String, maxzoom: Int, bounds: List<Double>?, feedStyle: JsonObject?): Boolean {
    if (feed in mounted) return false
    val source = "portolan-tiles-$feed"
    if (style.getSource(source) == null) {
        val spec = buildMap<String, JsonElement> {
            put("type", JsonPrimitive("vector"))
            put("tiles", JsonArray(listOf(JsonPrimitive(tiles))))
            put("minzoom", JsonPrimitive(0))
            put("maxzoom", JsonPrimitive(maxzoom))
            bounds?.takeIf { it.size == 4 }?.let { b -> put("bounds", JsonArray(b.map(::JsonPrimitive))) }
        }
        if (report(source, style.addSourceFromJson(source, JsonObject(spec).toString()).error)) return false
    }
    mounted += feed
    for (ribbon in layers.ribbons(feed, modeStyle(feedStyle))) addRibbon(ribbon.spec, ribbon.opacity, ribbon.ramp)
    return true
}

/** `addRibbonLayer`: solid under the buildings (ramps over the steady runs), and a ghost over them at 28 %. */
private fun MountedNetwork.addRibbon(spec: JsonObject, opacity: JsonElement, ramp: Boolean) {
    val id = (spec["id"] as JsonPrimitive).content
    val theme = layers.theme
    val lowestRamp = { ghost: Boolean -> rampLayers.map { if (ghost) "$it-ghost" else it }.firstOrNull { style.getLayer(it) != null } }
    structural[id] = spec["filter"]
    val solidBelow = (if (!ramp) lowestRamp(false) else null) ?: theme.buildings?.takeIf { style.getLayer(it) != null } ?: theme.labelsBefore
    report(id, style.addLayerFromJson(spec.withPaint("line-opacity", opacity).toString(), solidBelow?.takeIf { style.getLayer(it) != null }).error)
    if (ramp) rampLayers += id
    val buildings = theme.buildings?.takeIf { style.getLayer(it) != null } ?: return
    val ghost = "$id-ghost"
    structural[ghost] = spec["filter"]
    val ghostBelow = (if (!ramp) lowestRamp(true) else null) ?: theme.ghostBefore
    val ghostSpec = JsonObject(spec + ("id" to JsonPrimitive(ghost))).withPaint("line-opacity", occludedOpacity(opacity, layers.occludedOpacity))
    report(ghost, style.addLayerFromJson(ghostSpec.toString(), ghostBelow?.takeIf { style.getLayer(it) != null }).error)
}

private fun MountedNetwork.unmount(feed: String) {
    val prefix = "portolan-ribbon-"
    val suffix = "-$feed"
    for (id in structural.keys.filter { it.startsWith(prefix) && (it.endsWith(suffix) || it.endsWith("$suffix-ghost")) }) {
        style.removeLayer(id)
        structural.remove(id)
        rampLayers.remove(id)
    }
    style.removeSource("portolan-tiles-$feed")
    mounted -= feed
}

/** `applyTileFilters`: each ribbon's own filter with the class and hour clauses. */
private fun MountedNetwork.applyFilters(filters: NetworkFilters) {
    val clauses = listOfNotNull(filters.at?.let { actsFilter(it.day, it.hour) }, classFilter(filters.classesOff))
    for ((id, own) in structural) {
        if (style.getLayer(id) == null) continue
        val filter = composeFilter(own, clauses) ?: JsonPrimitive(true)
        report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("filter" to filter)).toString()))
    }
}

/** `hydrateSymbols`: every mounted source's stations and markers, filtered and prepared, into one source. */
/** True when what the map shows changed. */
private fun MountedNetwork.hydrate(filters: NetworkFilters, images: PortolanImages, rows: (String) -> Int): Boolean {
    val seen = SymbolDedup()
    val symbols = mutableListOf<Pair<Point, SymbolProps>>()
    for (feed in mounted) {
        val source = style.getSourceAs<VectorSource>("portolan-tiles-$feed") ?: continue
        for (layer in SYMBOL_LAYERS) {
            for (feature in source.querySourceFeatures(arrayOf(layer), null)) {
                val point = feature.geometry() as? Point ?: continue
                val props = feature.properties()?.entrySet()?.associate { (k, v) -> k to v.toKotlin() }.orEmpty() + ("_feed" to feed)
                val identity = "$layer|${props["name"] ?: ""}|${props["routes"] ?: ""}"
                if (seen.add(identity, point.longitude(), point.latitude())) symbols += point to props
            }
        }
    }
    val shown = shownSymbols(symbols, filters.at, filters.classesOff, rows, filters.fadeAt)
    val fingerprint = shown.fold(shown.size) { h, (point, p) ->
        31 * h + point.hashCode() + 7 * (p["icon"]?.hashCode() ?: 0) + 13 * (p["brow"]?.hashCode() ?: 0)
    }
    if (fingerprint == this.fingerprint) return false
    this.fingerprint = fingerprint
    val features = shown.map { (point, p) ->
        for (image in listOfNotNull(p["icon"], p["brow"])) {
            val name = image.toString()
            if (style.getImage(name) == null) images.draw(name)?.let { style.addImage(name, it) }
        }
        Feature.fromGeometry(point).also { f -> p.forEach { (k, v) -> f.addProperty(k, v) } }
    }
    style.getSourceAs<GeoJsonSource>(layers.stationSource)?.setGeoJson(FeatureCollection.fromFeatures(features))
    return true
}

/** The station under a tap, as the place path it opens; null when no station is there. */
private fun MountedNetwork.stationAt(map: MapLibreMap, at: PointF, box: Float): String? {
    val ids = layers.stopClickLayers.filter { style.getLayer(it) != null }.toTypedArray()
    if (ids.isEmpty()) return null
    val half = box / 2
    return map.queryRenderedFeatures(RectF(at.x - half, at.y - half, at.x + half, at.y + half), *ids)
        .firstNotNullOfOrNull { f -> stopTargetPath(f.properties()?.entrySet()?.associate { (k, v) -> k to v.toKotlin() }.orEmpty()) }
}

private fun JsonObject.withPaint(key: String, value: JsonElement): JsonObject {
    val paint = (this["paint"] as? JsonObject).orEmpty()
    return JsonObject(this + ("paint" to JsonObject(paint + (key to value))))
}

private fun GsonElement.toKotlin(): Any? = when {
    isJsonNull -> null
    this is GsonPrimitive && isNumber -> asDouble.let { if (it == Math.floor(it) && it in -1e15..1e15) it.toLong() else it }
    this is GsonPrimitive && isBoolean -> asBoolean
    this is GsonPrimitive -> asString
    else -> toString()
}

private fun Feature.addProperty(key: String, value: Any?) {
    when (value) {
        null -> Unit
        is Number -> addNumberProperty(key, value)
        is Boolean -> addBooleanProperty(key, value)
        else -> addStringProperty(key, value.toString())
    }
}

/** A runtime layer the engine refuses is the export disagreeing with Native: loud in debug, skipped otherwise. */
private fun report(what: String, error: String?): Boolean {
    if (error == null) return false
    android.util.Log.w("TransitNetwork", "$what: $error")
    return true
}
