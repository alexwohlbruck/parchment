package app.parchment.components.map.portolan

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.services.transit.PortolanService
import app.parchment.lib.transit.PortolanIndexEntry
import app.parchment.components.map.TransitLineDrawing
import app.parchment.components.map.liftRouteBand
import app.parchment.lib.transit.portolan.DrawnRoute
import app.parchment.lib.transit.portolan.DrawnStop
import app.parchment.lib.transit.portolan.IsolationView
import app.parchment.lib.transit.portolan.LngLat
import app.parchment.lib.transit.portolan.ModeStyle
import app.parchment.lib.transit.portolan.NARROWED_BULLET_ROW
import app.parchment.lib.transit.portolan.StopService
import app.parchment.lib.transit.portolan.SymbolView
import app.parchment.lib.transit.portolan.TripLeg
import app.parchment.lib.transit.portolan.drawableRoutes
import app.parchment.lib.transit.portolan.drawnHex
import app.parchment.lib.transit.portolan.drawnLines
import app.parchment.lib.transit.portolan.drawnStationSymbols
import app.parchment.lib.transit.portolan.mergeStopService
import app.parchment.lib.transit.portolan.narrowedMarkerSize
import app.parchment.lib.transit.portolan.probesAlong
import app.parchment.lib.transit.portolan.routeLineLayer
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import java.util.Objects
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

// The web's portolan-transit.service.ts for the whole network (15e, 15f): mounting, ribbons, ghosts, station symbols,
// line bullets, filters, theme, station and line taps, deck view's heights, and the network focus of 15g: isolation,
// drawn routes, the geometry override, narrowed stations, trip dim and hide, and the boards' service.

/** What the network is filtered to: the classes switched off and the hour judged, or null for every service; bullets fade by [fadeAt]. */
data class NetworkFilters(val classesOff: Set<String>, val at: ServiceHour?, val fadeAt: ServiceHour? = at)

/** What the network steps back for (15g): an open line page and its line, and the focused trip's modes and legs. */
data class NetworkFocus(
    val linePage: Boolean = false,
    val line: TransitLineDrawing? = null,
    val tripModes: List<String>? = null,
    val tripLegs: List<FocusLeg> = emptyList(),
)

/** A trip leg to find on the network: its line's route ids, and how to draw its stops when no pyramid draws it. */
data class FocusLeg(val routeIds: List<String>, val drawn: DrawnRoute)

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
/** How long a line page or a trip waits for its route among the ribbons before drawing it (`RECONCILE_DEADLINE_MS`). */
private const val RECONCILE_DEADLINE_MS = 2500L
private const val HYDRATION_IDLES = 6
/** Idles a drawn route keeps looking for the ribbon that could replace it. */
private const val UPGRADE_IDLES = 20
private const val STATION_MARKERS = "portolan-station-markers"
private const val STATION_LABELS = "portolan-station-labels"
private const val ISOLATED_LINE = "portolan-isolated-line"
private const val DRAWN_LINES = "portolan-drawn-lines"

/** Region and tier answers, kept for the session as the web's client service keeps them. */
private class NetworkCatalog {
    var regions: List<PortolanIndexEntry>? = null
    var merged: List<Pair<MergedTier, JsonObject?>>? = null
    val feedStyles = mutableMapOf<String, JsonObject?>()
}

/** One style's mounted network: what was added, so a filter change or teardown touches only that. */
private class MountedNetwork(val style: Style, val layers: PortolanLayers) {
    val mounted = linkedSetOf<String>()
    val addedImages = hashSetOf<String>()
    /** Each ribbon layer's own filter, recorded at creation, so live clauses recombine losslessly. */
    val structural = mutableMapOf<String, JsonElement?>()
    val rampLayers = mutableListOf<String>()
    val poiFilters = mutableMapOf<String, Expression?>()
    var fingerprint = 0
    var stationGen = 0
    /** Whether deck view raises the network (`elevateLines`); ribbons mounted later follow it. */
    var raised = false
    var ghostsVisible = true
    var activeFilters = NetworkFilters(emptySet(), null)
    var appliedFilterKey: Pair<ServiceHour?, Set<String>>? = null
    val paints = mutableMapOf<String, RibbonPaint>()
    var view: IsolationView? = null
    var mode = NetworkMode.Normal
    var narrowed = false
    var narrowedApplied: Boolean? = null
    /** Tokens found for routes, by route id and the first point probed, since a bare id repeats across feeds. */
    val tokens = mutableMapOf<String, String>()
    val modeStyles = mutableMapOf<String, ModeStyle>()
    /** The tiles' symbols as last read, which every narrowing re-filters without reading again. */
    var raw: List<Pair<Point, SymbolProps>> = emptyList()
    var rawFingerprint = 0
    var isolatedRoute: String? = null
    var isolatedStops: List<LngLat>? = null
    var tripLegs: List<TripLeg>? = null
    var service: StopService? = null
    var drawn: List<DrawnRoute>? = null
    var override: List<LngLat>? = null
    val lineKeys = mutableMapOf<String, Int>()

    fun symbolView(f: NetworkFilters) = SymbolView(f.at, f.classesOff, f.fadeAt, isolatedRoute, isolatedStops, tripLegs, drawn != null, service)
}

/** Counts a focus's idles while it waits for its route among the ribbons. */
private class FocusProgress {
    var idles = 0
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
        val cache = HashMap<String, Int>()
        val rowsOf: (String) -> Int = { name ->
            synchronized(measure) { cache.getOrPut(name) { estRows(name) { measure.measureText(it).toDouble() } } }
        }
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
        if (style == null || layers == null || !enabled || !style.isFullyLoaded) null
        else MountedNetwork(style, layers).also {
            it.activeFilters = currentFilters
            it.appliedFilterKey = currentFilters.at to currentFilters.classesOff
            it.ghostsVisible = state.buildings3d
        }
    }

    DisposableEffect(network) {
        val net = network ?: return@DisposableEffect onDispose {}
        net.addStations()
        net.hideTransitPois()
        onDispose { if (net.style.isFullyLoaded) net.teardown() }
    }

    LaunchedEffect(network, state.buildings3d) {
        network?.takeIf { it.style.isFullyLoaded }?.applyGhostsVisible(state.buildings3d)
    }

    LaunchedEffect(network, state.cameraIdles) {
        val net = network ?: return@LaunchedEffect
        val map = state.map ?: return@LaunchedEffect
        delay(SETTLE_MS)
        val regions = catalog.regions ?: service.regions().also { catalog.regions = it }
        val merged = catalog.merged ?: coroutineScope { MERGED_TIERS.map { async { service.mergedTier(it) } }.awaitAll() }
            .filterNotNull().also { catalog.merged = it }
        if (!net.style.isFullyLoaded) return@LaunchedEffect
        net.activeFilters = currentFilters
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
        if (changed) net.style.liftRouteBand()
        var unchanged = 0
        repeat(MAX_REREADS) {
            if (!net.style.isFullyLoaded || state.isMoving) return@LaunchedEffect
            val changedRead = net.readSymbols()
            if (changedRead || net.fingerprint == 0) {
                net.applyStations(net.symbolView(currentFilters), images, rows)
            }
            unchanged = if (changedRead || net.fingerprint == 0) 0 else unchanged + 1
            if (unchanged >= 2) return@LaunchedEffect
            delay(REREAD_MS)
        }
    }

    val focusKey = focus.line?.key ?: focus.tripLegs.joinToString("|") { it.routeIds.joinToString("+") + "@" + it.drawn.stops.size }
    val progress = remember(network, focusKey) { FocusProgress() }
    var deadline by remember(network, focusKey) { mutableStateOf(false) }
    LaunchedEffect(network, focusKey) {
        delay(RECONCILE_DEADLINE_MS)
        deadline = true
    }
    DisposableEffect(network) {
        onDispose { state.networkDrawsLine = false }
    }
    val dark = loaded?.source?.flavor == "dark"
    LaunchedEffect(network, focus, filters.at, state.cameraIdles, deadline, dark) {
        val net = network?.takeIf { it.style.isFullyLoaded } ?: return@LaunchedEffect
        val mode = networkMode(focus.linePage, focus.tripModes)
        if (!focus.linePage && mode == NetworkMode.Normal && net.mode == NetworkMode.Normal &&
            net.view == null && !net.narrowed && net.drawn == null && net.override == null && net.narrowedApplied == false
        ) {
            return@LaunchedEffect
        }
        progress.idles++
        val settled = deadline || progress.idles >= HYDRATION_IDLES
        val searching = !settled || progress.idles < HYDRATION_IDLES + UPGRADE_IDLES
        val dim = networkDim(dark)
        val line = focus.line?.takeIf { focus.linePage }
        var view: IsolationView? = null
        var isolated: String? = null
        var legs: List<TripLeg>? = null
        var drawn: List<DrawnRoute>? = null
        if (line != null) {
            val stops = line.stops.map { it.lng to it.lat }
            isolated = net.cachedToken(line.routeId, probesAlong(stops), searching)
            view = when {
                isolated != null -> IsolationView(isolated, false, dim, filters.at, overridden = line.override != null)
                settled -> IsolationView(null, true, dim, filters.at).also { drawn = listOf(line.drawnRoute()) }
                else -> null
            }
            net.isolatedStops = stops.takeIf { isolated != null }
            state.networkDrawsLine = view != null
        } else if (mode == NetworkMode.Dimmed) {
            view = IsolationView(null, true, dim, filters.at)
            val found = mutableListOf<TripLeg>()
            val rest = mutableListOf<DrawnRoute>()
            for (leg in focus.tripLegs) {
                val stops = leg.drawn.stops.map { it.lng to it.lat }
                val probes = probesAlong(stops)
                val routes = leg.routeIds.mapNotNull { net.cachedToken(it, probes, searching) }
                if (routes.isNotEmpty()) found += TripLeg(routes, stops) else rest += leg.drawn
            }
            legs = found.ifEmpty { null }
            drawn = rest.filter { it.stops.size >= 2 }.takeIf { settled && it.isNotEmpty() }
        }
        net.isolatedRoute = isolated
        net.tripLegs = legs
        net.setDrawn(drawn)
        net.setOverride(isolated?.let { line?.override }?.map { it[0] to it[1] }, isolated, line?.color)
        val narrowed = isolated != null || legs != null || drawn != null
        net.applyFocus(view, mode, narrowed)
        net.applyNarrowed(narrowed)
        net.applyStations(net.symbolView(currentFilters), images, rows)
    }

    val running = mergeStopService(state.stopService.values)
    LaunchedEffect(network, running) {
        val net = network?.takeIf { it.style.isFullyLoaded } ?: return@LaunchedEffect
        net.service = running
        net.applyStations(net.symbolView(currentFilters), images, rows)
    }

    LaunchedEffect(network, deck) {
        network?.takeIf { it.style.isFullyLoaded }?.raise(deck)
    }

    LaunchedEffect(network, filters) {
        val net = network?.takeIf { it.style.isFullyLoaded } ?: return@LaunchedEffect
        net.applyFilters(filters)
        net.applyStations(net.symbolView(filters), images, rows)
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

private fun MountedNetwork.ribbonVisibility(ghost: Boolean, mode: NetworkMode = this.mode): String =
    if (mode == NetworkMode.Hidden || (ghost && !ghostsVisible)) "none" else "visible"

private fun MountedNetwork.applyGhostsVisible(on: Boolean) {
    if (ghostsVisible == on) return
    ghostsVisible = on
    val vis = JsonObject(mapOf("layout" to JsonObject(mapOf("visibility" to JsonPrimitive(ribbonVisibility(ghost = true)))))).toString()
    for (id in paints.keys) {
        if (id.endsWith("-ghost") && style.getLayer(id) != null) report(id, style.setLayerPropertiesFromJson(id, vis))
    }
    for (id in listOf("$ISOLATED_LINE-ghost", "$DRAWN_LINES-ghost")) {
        if (style.getLayer(id) != null) report(id, style.setLayerPropertiesFromJson(id, vis))
    }
}

/** `applyRibbonDim`, `applyStationDim` and `applyNetworkVisibility`: every ribbon from its mounted paint, the symbols flat. */
private fun MountedNetwork.applyFocus(next: IsolationView?, nextMode: NetworkMode, nextNarrowed: Boolean, force: Boolean = false) {
    if (!force && next == view && nextMode == mode && nextNarrowed == narrowed) return
    view = next
    mode = nextMode
    narrowed = nextNarrowed
    val shown = IsolationView(null, false, 1.0, null)
    val solidVis = JsonObject(mapOf("visibility" to JsonPrimitive(ribbonVisibility(ghost = false, mode = nextMode))))
    val ghostVis = JsonObject(mapOf("visibility" to JsonPrimitive(ribbonVisibility(ghost = true, mode = nextMode))))
    for ((id, paint) in paints) {
        if (style.getLayer(id) == null) continue
        val v = next ?: shown
        val props = buildMap<String, JsonElement> {
            put("line-opacity", isolationOpacity(paint.opacity, v))
            paint.width?.let { put("line-width", isolationWidth(it, v)) }
            paint.offset?.let { put("line-offset", isolationOffset(it, v) ?: it) }
        }
        val vis = if (id.endsWith("-ghost")) ghostVis else solidVis
        report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("paint" to JsonObject(props), "layout" to vis)).toString()))
    }
    for (id in listOf(ISOLATED_LINE, "$ISOLATED_LINE-ghost", DRAWN_LINES, "$DRAWN_LINES-ghost")) {
        val vis = if (id.endsWith("-ghost")) ghostVis else solidVis
        if (style.getLayer(id) != null) report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("layout" to vis)).toString()))
    }
    val symbolOpacity = JsonPrimitive(if (next?.networkDimmed == true && !nextNarrowed) next.dim else 1.0)
    for (spec in layers.symbols()) {
        val id = (spec["id"] as JsonPrimitive).content
        if (style.getLayer(id) == null) continue
        val paint = JsonObject(mapOf("icon-opacity" to symbolOpacity, "text-opacity" to symbolOpacity))
        report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("paint" to paint, "layout" to solidVis)).toString()))
    }
}

/** `applyStationZoomRelax` and `applyStationScale`: narrowed stops show from z0, strips included, with dots as wide as the line. */
private fun MountedNetwork.applyNarrowed(on: Boolean) {
    if (narrowedApplied == on) return
    narrowedApplied = on
    for (spec in layers.symbols()) {
        val id = (spec["id"] as JsonPrimitive).content
        if (id != STATION_MARKERS && id != STATION_LABELS) continue
        val layer = style.getLayer(id) ?: continue
        val usual = (spec["minzoom"] as? JsonPrimitive)?.content?.toFloatOrNull() ?: 0f
        layer.minZoom = if (on) 0f else usual
        val layout = spec["layout"] as? JsonObject ?: continue
        val key = if (id == STATION_MARKERS) "icon-size" else "icon-image"
        val base = layout[key] ?: continue
        val value = when {
            !on -> base
            id == STATION_MARKERS -> narrowedMarkerSize(base)
            else -> NARROWED_BULLET_ROW
        }
        report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("layout" to JsonObject(mapOf(key to value)))).toString()))
    }
}

/** `setDrawnRoutes`: the lines no pyramid draws, in a ribbon's style; their stops ride along in the station source. */
private fun MountedNetwork.setDrawn(next: List<DrawnRoute>?) {
    val routes = drawableRoutes(next).ifEmpty { null }
    drawn = routes
    syncLine(DRAWN_LINES, drawnLines(routes), JsonPrimitive(1), JsonPrimitive(1))
}

/** `setIsolatedRouteGeometry`: the running span drawn as the isolated line, in its ribbon's colour and class, when the tiles' is wrong. */
private fun MountedNetwork.setOverride(next: List<LngLat>?, token: String?, fallback: String?) {
    override = next
    val look = if (next != null && token != null) ribbonLook(token) else null
    val color = look?.second?.let { "#$it" } ?: "#${drawnHex(fallback)}"
    val mode = look?.third
    val style = look?.first?.let(modeStyles::get)
    val line = next?.takeIf { it.size >= 2 }?.let { listOf(it to color) }.orEmpty()
    syncLine(ISOLATED_LINE, line, style?.width ?: JsonPrimitive(1), style?.opacity ?: JsonPrimitive(1), mode)
}

/** `addRouteLine`: lines solid under the buildings and a ghost over them, redrawn only when they change. */
private fun MountedNetwork.syncLine(id: String, lines: List<Pair<List<LngLat>, String>>, w: JsonElement, o: JsonElement, mode: String? = null) {
    val key = Objects.hash(lines, w, o, mode)
    if (lineKeys[id] == key && (lines.isEmpty() || style.getLayer(id) != null)) return
    lineKeys[id] = key
    style.removeLayer("$id-ghost")
    style.removeLayer(id)
    style.removeSource(id)
    if (lines.isEmpty()) return
    val features = lines.map { (coords, color) ->
        Feature.fromGeometry(LineString.fromLngLats(coords.map { Point.fromLngLat(it.first, it.second) })).apply {
            addStringProperty("color", color)
            mode?.let { addStringProperty("mode", it) }
        }
    }
    style.addSource(GeoJsonSource(id, FeatureCollection.fromFeatures(features), GeoJsonOptions().withTolerance(0f).withBuffer(128)))
    val buildings = layers.theme.buildings?.takeIf { style.getLayer(it) != null }
    val solidBelow = buildings ?: layers.theme.labelsBefore?.takeIf { style.getLayer(it) != null }
    report(id, style.addLayerFromJson(routeLineLayer(id, id, w, o, ghost = false, layers.occludedOpacity).toString(), solidBelow).error)
    if (buildings == null) return
    val ghostSpec = routeLineLayer("$id-ghost", id, w, o, ghost = true, layers.occludedOpacity)
    val ghostJson = if (ghostsVisible) ghostSpec else JsonObject(ghostSpec + ("layout" to JsonObject((ghostSpec["layout"] as? JsonObject).orEmpty() + ("visibility" to JsonPrimitive("none")))))
    report("$id-ghost", style.addLayerFromJson(ghostJson.toString(), layers.theme.ghostBefore?.takeIf { style.getLayer(it) != null }).error)
}

/** The feed, `route_color` and class of the ribbon carrying [token] (`isolatedLineStyle`); null when none is loaded. */
private fun MountedNetwork.ribbonLook(token: String): Triple<String, String?, String?>? {
    for (feed in mounted) {
        val features = style.getSourceAs<VectorSource>("portolan-tiles-$feed")?.querySourceFeatures(arrayOf("ribbons"), null).orEmpty()
        val hit = features.firstOrNull { f -> ",${f.getStringProperty("routes").orEmpty()},".contains(",$token,") } ?: continue
        val color = if (hit.hasNonNullValueForProperty("route_color")) hit.getStringProperty("route_color").ifEmpty { null } else null
        val mode = if (hit.hasNonNullValueForProperty("mode")) hit.getStringProperty("mode") else null
        return Triple(feed, color, mode)
    }
    return null
}

/** [routeId]'s token from the cache, else, while [search], the ribbons; only a hit is kept, so a miss is asked again. */
private fun MountedNetwork.cachedToken(routeId: String, probes: List<LngLat>, search: Boolean): String? {
    val key = "$routeId|${probes.firstOrNull()}"
    return tokens[key] ?: if (search) routeToken(routeId, probes)?.also { tokens[key] = it } else null
}

/** The line page's line as Portolan draws a route no pyramid covers: its own shape and its stops with their bullets. */
private fun TransitLineDrawing.drawnRoute() = DrawnRoute(
    color,
    line?.takeIf { it.size >= 2 }?.map { it[0] to it[1] },
    stops.map { DrawnStop(it.name, it.lng, it.lat, it.bullets) },
)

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
    if (style.getSource(layers.stationSource) == null) {
        style.addSource(GeoJsonSource(layers.stationSource, FeatureCollection.fromFeatures(emptyList()), GeoJsonOptions().withMaxZoom(16)))
    }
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
    for (id in listOf(ISOLATED_LINE, DRAWN_LINES)) {
        style.removeLayer("$id-ghost")
        style.removeLayer(id)
        style.removeSource(id)
    }
    for (spec in layers.symbols()) style.removeLayer((spec["id"] as JsonPrimitive).content)
    style.removeSource(layers.stationSource)
    addedImages.clear()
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
    val modes = modeStyle(feedStyle)
    modeStyles[feed] = modes
    for (ribbon in layers.ribbons(feed, modes)) addRibbon(ribbon.spec, ribbon.opacity, ribbon.ramp)
    return true
}

/** `addRibbonLayer`: solid under the buildings (ramps over the steady runs), and a ghost over them at 28 %. */
private fun MountedNetwork.addRibbon(spec: JsonObject, opacity: JsonElement, ramp: Boolean) {
    val id = (spec["id"] as JsonPrimitive).content
    val theme = layers.theme
    val lowestRamp = { ghost: Boolean -> rampLayers.map { if (ghost) "$it-ghost" else it }.firstOrNull { style.getLayer(it) != null } }
    val clauses = filterClauses(activeFilters)
    val composedFilter = composeFilter(spec["filter"], clauses)
    val paint = spec["paint"] as? JsonObject
    val activeView = view ?: IsolationView(null, false, 1.0, null)

    fun readySpec(layerId: String, layerOpacity: JsonElement, ghost: Boolean): JsonObject {
        val rp = RibbonPaint(layerOpacity, paint?.get("line-width"), paint?.get("line-offset"))
        structural[layerId] = spec["filter"]
        paints[layerId] = rp
        val basePaint = paint.orEmpty().toMutableMap().apply {
            put("line-opacity", isolationOpacity(rp.opacity, activeView))
            rp.width?.let { put("line-width", isolationWidth(it, activeView)) }
            rp.offset?.let { put("line-offset", isolationOffset(it, activeView) ?: it) }
        }
        val baseLayout = (spec["layout"] as? JsonObject).orEmpty().toMutableMap().apply {
            val vis = ribbonVisibility(ghost)
            if (vis != "visible") put("visibility", JsonPrimitive(vis))
        }
        val out = spec.toMutableMap()
        out["id"] = JsonPrimitive(layerId)
        out["paint"] = JsonObject(basePaint)
        if (baseLayout.isNotEmpty()) out["layout"] = JsonObject(baseLayout)
        if (composedFilter != null) out["filter"] = composedFilter
        return JsonObject(out)
    }

    val solidBelow = (if (!ramp) lowestRamp(false) else null) ?: theme.buildings?.takeIf { style.getLayer(it) != null } ?: theme.labelsBefore
    report(id, style.addLayerFromJson(readySpec(id, opacity, ghost = false).toString(), solidBelow?.takeIf { style.getLayer(it) != null }).error)
    if (raised) raiseLayer(id, true)
    if (ramp) rampLayers += id
    if (theme.buildings?.takeIf { style.getLayer(it) != null } == null) return
    val ghost = "$id-ghost"
    val ghostBelow = (if (!ramp) lowestRamp(true) else null) ?: theme.ghostBefore
    report(ghost, style.addLayerFromJson(readySpec(ghost, occludedOpacity(opacity, layers.occludedOpacity), ghost = true).toString(), ghostBelow?.takeIf { style.getLayer(it) != null }).error)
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
    modeStyles -= feed
}

private fun filterClauses(filters: NetworkFilters): List<JsonElement> =
    listOfNotNull(filters.at?.let { actsFilter(it.day, it.hour) }, classFilter(filters.classesOff))

/** `applyTileFilters`: each ribbon's own filter with the class and hour clauses. */
private fun MountedNetwork.applyFilters(filters: NetworkFilters) {
    activeFilters = filters
    val key = filters.at to filters.classesOff
    if (appliedFilterKey == key) return
    appliedFilterKey = key
    val clauses = filterClauses(filters)
    for ((id, own) in structural) {
        if (style.getLayer(id) == null) continue
        val filter = composeFilter(own, clauses) ?: JsonPrimitive(true)
        report(id, style.setLayerPropertiesFromJson(id, JsonObject(mapOf("filter" to filter)).toString()))
    }
}

/** `hydrateSymbols`: every mounted source's stations, markers and bullets, folded across cached zooms; true when they changed. */
private suspend fun MountedNetwork.readSymbols(): Boolean {
    val queried = mounted.mapNotNull { feed ->
        val source = style.getSourceAs<VectorSource>("portolan-tiles-$feed") ?: return@mapNotNull null
        feed to source.querySourceFeatures(SYMBOL_LAYERS, null)
    }
    val (symbols, fingerprint) = withContext(Dispatchers.Default) {
        val seen = SymbolDedup()
        val out = mutableListOf<Pair<Point, SymbolProps>>()
        for ((feed, features) in queried) {
            for (feature in features) {
                val point = feature.geometry() as? Point ?: continue
                val props = feature.properties()?.entrySet()?.associate { (k, v) -> k to v.toKotlin() }.orEmpty() + ("_feed" to feed)
                val ftype = props["ftype"]?.toString() ?: continue
                val identity = if (ftype == "cat") "cat|${props["route"]}|${props["band"]}|${props["label"]}|${props["vec"]}"
                else "$ftype|${props["name"] ?: ""}|${props["routes"] ?: ""}"
                val prepared = if (ftype == "cat") catAnchors(props) ?: continue else props
                val earlier = seen.earlier(identity, point.longitude(), point.latitude(), out.size)
                if (earlier == null) out += point to prepared
                else out[earlier] = out[earlier].let { (at, kept) -> at to preferRaised(kept, prepared) }
            }
        }
        val fp = out.fold(out.size) { h, (point, p) -> 31 * h + point.hashCode() + 7 * (p["routes"]?.hashCode() ?: 0) + 17 * (p["elevation"]?.hashCode() ?: 0) }
        out to fp
    }
    raw = symbols
    if (fingerprint == rawFingerprint) return false
    rawFingerprint = fingerprint
    return true
}

/** `applyStations`: the symbols [view] shows, with any drawn route's stops, into the station source when they changed. */
private suspend fun MountedNetwork.applyStations(view: SymbolView, images: PortolanImages, rows: (String) -> Int) {
    val gen = ++stationGen
    val snapshot = raw
    val drawnSnapshot = drawn
    val prevFingerprint = this.fingerprint
    val prepared = withContext(Dispatchers.Default) {
        val drawnSymbols = drawnStationSymbols(drawnSnapshot, rows).map { (at, p) -> Point.fromLngLat(at.first, at.second) to p }
        val shown = shownSymbols(snapshot, view, rows) { it.longitude() to it.latitude() } + drawnSymbols
        val fp = shown.fold(shown.size) { h, (point, p) ->
            31 * h + point.hashCode() + 7 * (p["icon"]?.hashCode() ?: 0) + 13 * (p["brow"]?.hashCode() ?: 0) + 17 * (p["elevation"]?.hashCode() ?: 0) + 19 * (p["name"]?.hashCode() ?: 0)
        }
        if (fp == prevFingerprint) return@withContext null
        val neededImages = linkedSetOf<String>()
        val features = shown.map { (point, p) ->
            p["icon"]?.toString()?.let(neededImages::add)
            p["brow"]?.toString()?.let(neededImages::add)
            catBulletId(p)?.let(neededImages::add)
            Feature.fromGeometry(point).also { f -> p.forEach { (k, v) -> f.addProperty(k, v) } }
        }
        Triple(fp, neededImages, FeatureCollection.fromFeatures(features))
    } ?: return
    if (gen != stationGen || !style.isFullyLoaded) return
    val (fp, neededImages, collection) = prepared
    this.fingerprint = fp
    val batch = HashMap<String, Bitmap>()
    for (name in neededImages) {
        if (name in addedImages) continue
        images.draw(name)?.let { batch[name] = it }
    }
    if (batch.isNotEmpty()) {
        style.addImages(batch)
        addedImages.addAll(batch.keys)
    }
    style.getSourceAs<GeoJsonSource>(layers.stationSource)?.setGeoJson(collection)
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
