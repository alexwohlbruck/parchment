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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.services.transit.PortolanService
import app.parchment.lib.transit.PortolanIndexEntry
import app.parchment.lib.transit.portolan.IsolationView
import app.parchment.lib.transit.portolan.MERGED_TIERS
import app.parchment.lib.transit.portolan.NetworkMode
import app.parchment.lib.transit.portolan.RibbonFeature
import app.parchment.lib.transit.portolan.isolationOffset
import app.parchment.lib.transit.portolan.isolationOpacity
import app.parchment.lib.transit.portolan.isolationWidth
import app.parchment.lib.transit.portolan.networkDim
import app.parchment.lib.transit.portolan.networkMode
import app.parchment.lib.transit.portolan.pickRouteToken
import app.parchment.lib.transit.portolan.routeTokenCandidates
import app.parchment.lib.transit.portolan.MergedTier
import app.parchment.lib.transit.portolan.PortolanLayers
import app.parchment.lib.transit.portolan.PortolanRouteRef
import app.parchment.lib.transit.portolan.ServiceHour
import app.parchment.lib.transit.portolan.SymbolDedup
import app.parchment.lib.transit.portolan.SymbolProps
import app.parchment.lib.transit.portolan.Viewport
import app.parchment.lib.transit.portolan.actsFilter
import app.parchment.lib.transit.portolan.catAnchors
import app.parchment.lib.transit.portolan.isCat
import app.parchment.lib.transit.portolan.routeRefFor
import app.parchment.lib.transit.portolan.classFilter
import app.parchment.lib.transit.portolan.composeFilter
import app.parchment.lib.transit.portolan.estRows
import app.parchment.lib.transit.portolan.modeStyle
import app.parchment.lib.transit.portolan.occludedOpacity
import app.parchment.lib.transit.portolan.perFeedRegions
import app.parchment.lib.transit.portolan.planMounts
import app.parchment.lib.transit.portolan.preferRaised
import app.parchment.lib.transit.portolan.pyramidTiles
import app.parchment.lib.transit.portolan.shownSymbols
import app.parchment.lib.transit.portolan.stopTargetPath
import com.google.gson.JsonArray as GsonArray
import com.google.gson.JsonElement as GsonElement
import com.google.gson.JsonPrimitive as GsonPrimitive
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

// The web's portolan-transit.service.ts for the whole network (15e, 15f): mounting, ribbons, ghosts, station symbols,
// line bullets, filters, theme, station and line taps, deck view's heights, and the network focus of 15g (isolation, trip dim).

/** What the network is filtered to: the classes switched off and the hour judged, or null for every service; bullets fade by [fadeAt]. */
data class NetworkFilters(val classesOff: Set<String>, val at: ServiceHour?, val fadeAt: ServiceHour? = at)

/** What the network steps back for (15g): the open line page's route and points along it, and the focused trip's modes. */
data class NetworkFocus(val lineRouteId: String? = null, val along: List<Pair<Double, Double>> = emptyList(), val tripModes: List<String>? = null)

/**
 * A ribbon's paint as it was mounted, which every focus is computed from and restores to. A legacy `{stops}` function
 * (the ferry lanes') can't nest in an expression, so it's left as it is.
 */
private class RibbonPaint(val opacity: JsonElement, width: JsonElement?, offset: JsonElement?) {
    val width = width?.takeUnless { it is JsonObject }
    val offset = offset?.takeUnless { it is JsonObject }
}

private const val TAP_BOX_DP = 44f
/** What lies right under the finger is asked first, so a bullet beside a station's name still opens its line. */
private const val EXACT_BOX_DP = 8f
private val SYMBOL_LAYERS = arrayOf("stations", "markers", "cat")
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
    /** Whether deck view raises the network (`elevateLines`); ribbons mounted later follow it. */
    var raised = false
    val paints = mutableMapOf<String, RibbonPaint>()
    var view: IsolationView? = null
    var mode = NetworkMode.Normal
    /** The token found for a line page's route, by the route id it was found for. */
    var token: Pair<String, String>? = null
}

/**
 * Draws Portolan's network while [enabled]: the feeds in view as ribbons (solid under the 3D buildings, a ghost
 * over them), one station source with markers, names and bullet strips, and the basemap's own transit stops
 * filtered out, with line bullets riding the ribbons. While [deck] is on, the network follows its heights. A station
 * tap calls [onStation] with its place path; a bullet tap calls [onRoute] with the line it resolves to.
 */
@Composable
fun TransitNetworkEffect(
    state: MapCanvasState,
    layers: PortolanLayers?,
    enabled: Boolean,
    filters: NetworkFilters,
    deck: Boolean,
    onStation: (String) -> Unit,
    onRoute: (feedId: String, routeId: String) -> Unit,
    focus: NetworkFocus = NetworkFocus(),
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
    val currentOnRoute by rememberUpdatedState(onRoute)
    val routes = container.transitRoutesService
    val scope = rememberCoroutineScope()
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
        if (changed) {
            net.applyFilters(currentFilters)
            net.applyFocus(net.view, net.mode, force = true)
        }
        var unchanged = 0
        repeat(MAX_REREADS) {
            if (!net.style.isFullyLoaded || state.isMoving) return@LaunchedEffect
            val changedRead = net.hydrate(currentFilters, images, rows)
            unchanged = if (changedRead || net.fingerprint == 0) 0 else unchanged + 1
            if (unchanged >= 2) return@LaunchedEffect
            delay(REREAD_MS)
        }
    }

    val linePage = focus.lineRouteId != null
    DisposableEffect(network, linePage) {
        onDispose { state.networkIsolatesLine = false }
    }
    LaunchedEffect(network, focus, filters.at, state.cameraIdles) {
        val net = network?.takeIf { it.style.isFullyLoaded } ?: return@LaunchedEffect
        val routeId = focus.lineRouteId
        val token = routeId?.let { id -> net.token?.takeIf { it.first == id }?.second ?: net.routeToken(id, focus.along)?.also { net.token = id to it } }
        val mode = networkMode(linePage, focus.tripModes)
        val dark = loaded?.source?.flavor == "dark"
        net.applyFocus(IsolationView(token, mode == NetworkMode.Dimmed, networkDim(dark), filters.at), mode)
        state.networkIsolatesLine = token != null
    }

    LaunchedEffect(network, deck) {
        network?.takeIf { it.style.isFullyLoaded }?.raise(deck)
    }

    LaunchedEffect(network, filters) {
        val net = network?.takeIf { it.style.isFullyLoaded } ?: return@LaunchedEffect
        net.applyFilters(filters)
        net.fingerprint = 0
        net.hydrate(filters, images, rows)
    }

    DisposableEffect(network, state.map) {
        val net = network
        val map = state.map
        if (net == null || map == null) return@DisposableEffect onDispose {}
        val tap: (PointF) -> Boolean = tap@{ at ->
            if (!net.style.isFullyLoaded) return@tap false
            for (box in floatArrayOf(EXACT_BOX_DP, TAP_BOX_DP).map { it * density }) {
                net.stationAt(map, at, box)?.let { path ->
                    currentOnStation(path)
                    return@tap true
                }
                net.routeAt(map, at, box)?.let { ref ->
                    scope.launch { routes.resolveRoute(ref)?.let { (feed, route) -> currentOnRoute(feed, route) } }
                    return@tap true
                }
            }
            false
        }
        state.onPriorityTap = tap
        onDispose { if (state.onPriorityTap === tap) state.onPriorityTap = null }
    }
}

/** `applyRibbonDim`, `applyStationDim` and `applyNetworkVisibility`: every ribbon from its mounted paint, the symbols flat. */
private fun MountedNetwork.applyFocus(next: IsolationView?, nextMode: NetworkMode, force: Boolean = false) {
    if (!force && next == view && nextMode == mode) return
    view = next
    mode = nextMode
    val shown = IsolationView(null, false, 1.0, null)
    for ((id, paint) in paints) {
        if (style.getLayer(id) == null) continue
        val v = next ?: shown
        val props = buildMap<String, JsonElement> {
            put("line-opacity", isolationOpacity(paint.opacity, v))
            paint.width?.let { put("line-width", isolationWidth(it, v)) }
            paint.offset?.let { put("line-offset", isolationOffset(it, v) ?: it) }
        }
        val visibility = JsonPrimitive(if (nextMode == NetworkMode.Hidden) "none" else "visible")
        report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("paint" to JsonObject(props), "layout" to JsonObject(mapOf("visibility" to visibility)))).toString()))
    }
    val symbolOpacity = JsonPrimitive(if (nextMode == NetworkMode.Dimmed) next?.dim ?: 1.0 else 1.0)
    for (spec in layers.symbols()) {
        val id = (spec["id"] as JsonPrimitive).content
        if (style.getLayer(id) == null) continue
        val paint = JsonObject(mapOf("icon-opacity" to symbolOpacity, "text-opacity" to symbolOpacity))
        val layout = JsonObject(mapOf("visibility" to JsonPrimitive(if (nextMode == NetworkMode.Hidden) "none" else "visible")))
        report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("paint" to paint, "layout" to layout)).toString()))
    }
}

/** `portolanRouteToken`: what the mounted ribbons call [routeId] around [along], or null when no pyramid draws it. */
private fun MountedNetwork.routeToken(routeId: String, along: List<Pair<Double, Double>>): String? {
    val ribbons = mounted.flatMap { feed ->
        style.getSourceAs<VectorSource>("portolan-tiles-$feed")?.querySourceFeatures(arrayOf("ribbons"), null).orEmpty().map { f ->
            val lines = when (val g = f.geometry()) {
                is LineString -> listOf(g.coordinates())
                is MultiLineString -> g.coordinates()
                else -> emptyList()
            }
            RibbonFeature(f.getStringProperty("routes").orEmpty(), lines.map { line -> line.map { it.longitude() to it.latitude() } })
        }
    }
    return pickRouteToken(routeTokenCandidates(ribbons, routeId, along))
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
    val paint = spec["paint"] as? JsonObject
    paints[id] = RibbonPaint(opacity, paint?.get("line-width"), paint?.get("line-offset"))
    val solidBelow = (if (!ramp) lowestRamp(false) else null) ?: theme.buildings?.takeIf { style.getLayer(it) != null } ?: theme.labelsBefore
    report(id, style.addLayerFromJson(spec.withPaint("line-opacity", opacity).toString(), solidBelow?.takeIf { style.getLayer(it) != null }).error)
    if (raised) raiseLayer(id, true)
    if (ramp) rampLayers += id
    val buildings = theme.buildings?.takeIf { style.getLayer(it) != null } ?: return
    val ghost = "$id-ghost"
    structural[ghost] = spec["filter"]
    paints[ghost] = RibbonPaint(occludedOpacity(opacity, layers.occludedOpacity), paint?.get("line-width"), paint?.get("line-offset"))
    val ghostBelow = (if (!ramp) lowestRamp(true) else null) ?: theme.ghostBefore
    val ghostSpec = JsonObject(spec + ("id" to JsonPrimitive(ghost))).withPaint("line-opacity", occludedOpacity(opacity, layers.occludedOpacity))
    report(ghost, style.addLayerFromJson(ghostSpec.toString(), ghostBelow?.takeIf { style.getLayer(it) != null }).error)
    if (raised) raiseLayer(ghost, true)
}

/** `elevateLines` for the network: ribbons on their profiles (ghosts unoccluded) and station symbols at their heights. */
private fun MountedNetwork.raise(on: Boolean) {
    if (raised == on) return
    raised = on
    structural.keys.filter { style.getLayer(it) != null }.forEach { raiseLayer(it, on) }
    val elevation = layers.elevation ?: return
    val height = if (on) elevation["stationHeight"] ?: JsonNull else JsonNull
    val anchor = if (on) elevation["stationAnchor"] ?: JsonNull else JsonNull
    for (spec in layers.symbols()) {
        val id = (spec["id"] as JsonPrimitive).content
        if (style.getLayer(id) == null) continue
        val layout = JsonObject(mapOf("symbol-height-offset" to height, "symbol-height-anchor" to anchor))
        report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("layout" to layout)).toString()))
    }
}

private fun MountedNetwork.raiseLayer(id: String, on: Boolean) {
    val profile = if (on) layers.elevation?.get("profile") ?: return else JsonNull
    val paint = buildMap<String, JsonElement> {
        put("line-pitch-alignment", if (on) JsonPrimitive("viewport") else JsonNull)
        if (id.endsWith("-ghost")) put("line-depth-occlusion-factor", if (on) JsonPrimitive(0) else JsonNull)
    }
    val props = JsonObject(mapOf("layout" to JsonObject(mapOf("line-elevation-profile" to profile)), "paint" to JsonObject(paint)))
    report(id, style.setLayerPropertiesFromJson(id, props.toString()))
}

private fun MountedNetwork.unmount(feed: String) {
    val prefix = "portolan-ribbon-"
    val suffix = "-$feed"
    for (id in structural.keys.filter { it.startsWith(prefix) && (it.endsWith(suffix) || it.endsWith("$suffix-ghost")) }) {
        style.removeLayer(id)
        structural.remove(id)
        paints.remove(id)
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
                val identity = if (layer == "cat") "cat|${props["route"]}|${props["band"]}|${props["label"]}|${props["vec"]}"
                else "$layer|${props["name"] ?: ""}|${props["routes"] ?: ""}"
                val prepared = if (layer == "cat") catAnchors(props) ?: continue else props
                val earlier = seen.earlier(identity, point.longitude(), point.latitude(), symbols.size)
                if (earlier == null) symbols += point to prepared
                else symbols[earlier] = symbols[earlier].let { (at, kept) -> at to preferRaised(kept, prepared) }
            }
        }
    }
    val shown = shownSymbols(symbols, filters.at, filters.classesOff, rows, filters.fadeAt)
    val fingerprint = shown.fold(shown.size) { h, (point, p) ->
        31 * h + point.hashCode() + 7 * (p["icon"]?.hashCode() ?: 0) + 13 * (p["brow"]?.hashCode() ?: 0) + 17 * (p["elevation"]?.hashCode() ?: 0)
    }
    if (fingerprint == this.fingerprint) return false
    this.fingerprint = fingerprint
    val features = shown.map { (point, p) ->
        for (image in listOfNotNull(p["icon"], p["brow"], catBulletId(p))) {
            val name = image.toString()
            if (style.getImage(name) == null) images.draw(name)?.let { style.addImage(name, it) }
        }
        Feature.fromGeometry(point).also { f -> p.forEach { (k, v) -> f.addProperty(k, v) } }
    }
    style.getSourceAs<GeoJsonSource>(layers.stationSource)?.setGeoJson(FeatureCollection.fromFeatures(features))
    return true
}

/** The bullet image `portolan-cats` asks a word-free bullet for (`concat('blt-', hex, '-', shape, '-', label)`). */
private fun catBulletId(p: SymbolProps): String? =
    if (isCat(p) && p["text"] != true) "blt-${p["hex"] ?: ""}-${p["shape"] ?: ""}-${p["label"] ?: ""}" else null

/** The line bullet under a tap, as the route it names; null when none is there. */
private fun MountedNetwork.routeAt(map: MapLibreMap, at: PointF, box: Float): PortolanRouteRef? {
    val ids = layers.routeClickLayers.filter { style.getLayer(it) != null }.toTypedArray()
    if (ids.isEmpty()) return null
    val half = box / 2
    return map.queryRenderedFeatures(RectF(at.x - half, at.y - half, at.x + half, at.y + half), *ids).firstNotNullOfOrNull { f ->
        val point = f.geometry() as? Point ?: return@firstNotNullOfOrNull null
        routeRefFor(f.properties()?.entrySet()?.associate { (k, v) -> k to v.toKotlin() }.orEmpty(), point.longitude(), point.latitude())
    }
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
        is List<*> -> addProperty(key, GsonArray().apply { value.forEach { add((it as Number)) } })
        else -> addStringProperty(key, value.toString())
    }
}

/** A runtime layer the engine refuses is the export disagreeing with Native: loud in debug, skipped otherwise. */
private fun report(what: String, error: String?): Boolean {
    if (error == null) return false
    android.util.Log.w("TransitNetwork", "$what: $error")
    return true
}
