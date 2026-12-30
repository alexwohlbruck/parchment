package app.parchment.components.map.engine

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.DEFAULT_LINE_COLOR
import app.parchment.components.map.LABEL_HALO
import app.parchment.components.map.LABEL_INK
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.MarkerRenderer
import app.parchment.components.map.TransitLineDrawing
import app.parchment.components.map.VehicleDrawing
import app.parchment.components.map.badgeImage
import app.parchment.components.map.glide
import app.parchment.components.map.headingImage
import app.parchment.components.map.hex
import app.parchment.components.map.look
import app.parchment.components.map.portolan.NetworkFilters
import app.parchment.components.map.portolan.RECONCILE_DEADLINE_MS
import app.parchment.components.map.portolan.TransitNetworkWishes
import app.parchment.components.map.portolan.focusRoute
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.directions.gtfsVehicleIcon
import app.parchment.lib.transit.PORTOLAN_CLASSES
import app.parchment.lib.transit.VehicleTrackSet
import app.parchment.lib.transit.portolan.DrawnRoute
import app.parchment.lib.transit.portolan.LngLat
import app.parchment.lib.transit.portolan.NetworkMode
import app.parchment.lib.transit.portolan.NetworkPlan
import app.parchment.lib.transit.portolan.ServiceHour
import app.parchment.lib.transit.portolan.StopService
import app.parchment.lib.transit.portolan.drawableRoutes
import app.parchment.lib.transit.portolan.drawnHex
import app.parchment.lib.transit.portolan.mergeStopService
import app.parchment.lib.transit.portolan.networkMode
import app.parchment.lib.transit.portolan.planLine
import app.parchment.lib.transit.portolan.planTrip
import app.parchment.lib.transit.portolan.routeRefFor
import app.parchment.lib.transit.portolan.stopTargetPath
import app.parchment.lib.transit.routeHex
import app.parchment.types.Coordinates
import dev.ressel.ResselMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal const val VEHICLES_OVERLAY = "vehicles"

/** How often the network is asked for a focused route while its tiles come, and how often in all. */
private const val SEARCH_STEP_MS = 500L
private const val SEARCHES = 24

/** The library draws the whole map for every step of a vehicle, so they go in fewer than MapLibre's. */
private const val GLIDE_STEP_MS = 100L

/** Degrees between two pictures of a heading; the library does not turn a point's picture. */
private const val HEADING_STEP = 10

/** Portolan's network, which the library fetches from [address] and letters by itself, the open line and live vehicles. */
@Composable
internal fun ResselTransitEffects(map: ResselMap, state: MapCanvasState, address: String, dark: Boolean) {
    val wishes = state.transitNetwork
    val planned = wishes?.let { ResselNetworkEffect(map, state, address, it) } ?: false
    PlainLineEffect(map, state.transitLine?.takeUnless { planned }, dark)
    VehiclesEffect(map, state)
}

/** Whether the network draws the open line itself. */
@Composable
private fun ResselNetworkEffect(map: ResselMap, state: MapCanvasState, address: String, wishes: TransitNetworkWishes): Boolean {
    DisposableEffect(map, address) {
        map.openTransit(address)
        onDispose { map.openTransit("") }
    }
    val focus = wishes.focus
    val line = focus.line?.takeIf { focus.linePage }
    val mode = networkMode(focus.linePage, focus.tripModes)
    val tokens = remember(map) { ConcurrentHashMap<String, String>() }
    var plan by remember(map, line?.key, focus.linePage, mode) { mutableStateOf(NetworkPlan()) }
    LaunchedEffect(map, line, mode, focus.tripLegs, state.cameraIdles) {
        if (line == null && mode != NetworkMode.Dimmed) return@LaunchedEffect
        repeat(SEARCHES) { step ->
            val settled = plan.drawn != null || step * SEARCH_STEP_MS >= RECONCILE_DEADLINE_MS
            val next = withContext(Dispatchers.Default) {
                val token = { route: String, along: List<LngLat> ->
                    val key = "$route|${along.firstOrNull()}"
                    tokens[key] ?: map.transitToken(tokenJson(route, along)).ifEmpty { null }?.also { tokens[key] = it }
                }
                if (line != null) planLine(line.focusRoute(), settled, token) else planTrip(focus.tripLegs, settled, token)
            }
            plan = next
            val found = if (line != null) next.isolated != null else next.legs.orEmpty().size == focus.tripLegs.size
            if (found) return@LaunchedEffect
            delay(SEARCH_STEP_MS)
        }
    }

    val drawn = drawnJson(plan.drawn)
    val aim = focusJson(plan, line)
    val view = networkJson(wishes.filters, mode, plan, mergeStopService(state.stopService.values))
    LaunchedEffect(map, address, drawn) { map.drawTransit(drawn) }
    LaunchedEffect(map, address, aim) { map.focusTransit(aim) }
    LaunchedEffect(map, address, view) { map.showTransit(view) }

    val connection by LocalAppContainer.current.connectivity.status.collectAsStateWithLifecycle()
    LaunchedEffect(map, address, connection) { map.refreshTransit() }
    return plan.isolated != null || plan.drawn != null
}

/** Opens what was tapped of the network; false when that is nothing it knows. */
internal fun TransitNetworkWishes.tapped(tap: ResselEvent.Tap): Boolean {
    val about = tap.transit ?: return false
    stopTargetPath(about)?.let {
        onStation(it)
        return true
    }
    val at = tap.transitAt ?: return false
    onBullet(routeRefFor(about, at.lng, at.lat) ?: return false)
    return true
}

private fun pairs(points: List<LngLat>) = JsonArray(points.map { (lng, lat) -> JsonArray(listOf(JsonPrimitive(lng), JsonPrimitive(lat))) })

private fun hourJson(hour: ServiceHour?) = hour?.let {
    buildJsonObject {
        put("day", it.day)
        put("hour", it.hour)
    }
} ?: JsonNull

private fun strings(values: Iterable<String>) = JsonArray(values.map(::JsonPrimitive))

internal fun tokenJson(route: String, along: List<LngLat>) = buildJsonObject {
    put("route", route)
    put("along", pairs(along))
}.toString()

/** What of the network shows. Every setting is named, so none stays from before. */
internal fun networkJson(filters: NetworkFilters, mode: NetworkMode, plan: NetworkPlan, boards: StopService?) = buildJsonObject {
    put("visible", mode != NetworkMode.Hidden)
    put("modes", strings(PORTOLAN_CLASSES - filters.classesOff))
    put("at", hourJson(filters.at))
    put("now", hourJson(filters.fadeAt))
    put("network", if (mode == NetworkMode.Dimmed || plan.drawn != null) "faint" else "full")
    put("legs", plan.legs?.let { legs ->
        JsonArray(legs.map { leg ->
            buildJsonObject {
                put("routes", strings(leg.routes))
                put("stops", pairs(leg.stops))
            }
        })
    } ?: JsonNull)
    put("boards", boards?.let { JsonObject(it.mapValues { (_, routes) -> strings(routes) }) } ?: JsonNull)
}.toString()

/** The open line brought forward, or nothing. */
internal fun focusJson(plan: NetworkPlan, line: TransitLineDrawing?): String {
    val route = plan.isolated ?: return ""
    return buildJsonObject {
        put("route", route)
        plan.stops?.let { put("stops", pairs(it)) }
        line?.override?.let { path ->
            put("path", pairs(path.map { it[0] to it[1] }))
            line.color?.let { put("color", "#${drawnHex(it)}") }
        }
    }.toString()
}

/** Routes no tile has, with their stops. */
internal fun drawnJson(routes: List<DrawnRoute>?): String = buildJsonArray {
    drawableRoutes(routes).forEach { route ->
        add(
            buildJsonObject {
                put("color", "#${drawnHex(route.color)}")
                route.coordinates?.let { put("path", pairs(it)) }
                putJsonArray("stops") {
                    route.stops.forEach { stop ->
                        add(
                            buildJsonObject {
                                put("name", stop.name)
                                put("at", pairs(listOf(stop.lng to stop.lat))[0])
                                putJsonArray("lines") {
                                    stop.bullets.forEach { bullet ->
                                        add(
                                            buildJsonObject {
                                                put("label", bullet.label)
                                                put("color", "#${drawnHex(bullet.color)}")
                                                bullet.shape?.let { put("shape", it) }
                                            },
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            },
        )
    }
}.toString()

/** The open line while the network does not draw it: its shape, and its stops with their names. */
@Composable
private fun PlainLineEffect(map: ResselMap, drawing: TransitLineDrawing?, dark: Boolean) {
    val color = drawing?.color?.ifEmpty { null }?.let(::routeHex) ?: DEFAULT_LINE_COLOR
    Overlay(map, "line", listOf(drawing), plainLineLook(color, dark)) { drawing?.let(::plainLineThings) }
}

internal fun plainLineThings(drawing: TransitLineDrawing): JsonArray = buildJsonArray {
    drawing.line?.takeIf { it.size >= 2 }?.let { line -> add(thing("line", "LineString", pairs(line.map { it[0] to it[1] }), emptyMap())) }
    val last = drawing.stops.lastIndex
    drawing.stops.forEachIndexed { i, stop ->
        val end = i == 0 || i == last
        val about = mapOf("name" to JsonPrimitive(stop.name), "radius" to JsonPrimitive(if (end) 6 else 4), "edge" to JsonPrimitive(if (end) 3.0 else 2.5))
        add(thing("stop-$i", "Point", position(Coordinates(stop.lat, stop.lng)), about))
    }
}

private fun plainLineLook(color: String, dark: Boolean) = look(order = 3) {
    val flavor = if (dark) "dark" else "light"
    putJsonObject("lines") {
        put("color", color)
        put("width", ramp(10.0 to 1, 13.0 to 2, 15.0 to 3, 16.0 to 3.6))
        put("cap", "round")
    }
    putJsonObject("circles") {
        put("color", "#FFFFFF")
        put("radius", get("radius"))
        put("edge", color)
        put("edgeWidth", get("edge"))
    }
    putJsonObject("points") {
        put("label", get("name"))
        put("whenCrowded", "hide")
    }
    putJsonObject("text") {
        put("size", 11)
        put("color", LABEL_INK.getValue(flavor))
        put("halo", LABEL_HALO.getValue(flavor))
        put("haloWidth", 1.6)
        put("maxWidth", 12)
        put("side", "right")
        put("gap", 11)
    }
}

/** Live vehicles, gliding between fixes, each over a wedge that points where it is heading. */
@Composable
private fun VehiclesEffect(map: ResselMap, state: MapCanvasState) {
    val context = LocalContext.current
    val service = LocalAppContainer.current.transitVehiclesService
    val density = context.resources.displayMetrics.density
    val pictures = remember(map) { ResselPictures(map, density) }
    val renderer = remember(context) { MarkerRenderer(context) }
    val tracks = remember(map) { VehicleTrackSet() }
    val reduced = rememberReduceMotion()
    val drawing = state.transitVehicles

    fun things(positions: Map<String, Coordinates>, shown: VehicleDrawing, now: Long, turn: Int): Pair<JsonArray, JsonArray> {
        val wedges = mutableListOf<JsonObject>()
        val badges = shown.vehicles.mapNotNull { vehicle ->
            val at = positions[vehicle.vehicleId] ?: return@mapNotNull null
            val look = vehicle.look(shown, now)
            fun mark(picture: String) = thing(
                vehicle.vehicleId, "Point", position(at),
                mapOf("picture" to JsonPrimitive(picture), "opacity" to JsonPrimitive(look.opacity), "size" to JsonPrimitive(look.size)),
            )
            look.heading?.let { heading ->
                val degrees = headingStep(heading, turn)
                wedges += mark(pictures.give("${vehicle.headingImage()}-$degrees") { renderer.vehicleHeading(vehicle.hex()).turned(degrees) })
            }
            mark(pictures.give(vehicle.badgeImage()) { renderer.vehicle(vehicle.hex(), gtfsVehicleIcon(vehicle.routeType)) })
        }
        return JsonArray(wedges) to JsonArray(badges)
    }

    val any = !drawing?.vehicles.isNullOrEmpty()
    DisposableEffect(map, any) {
        if (any) {
            map.openOverlay("$VEHICLES_OVERLAY-headings", vehicleLook(order = 19).toString())
            map.openOverlay(VEHICLES_OVERLAY, vehicleLook(order = 20).toString())
        } else {
            tracks.clear()
        }
        onDispose {
            map.closeOverlay("$VEHICLES_OVERLAY-headings")
            map.closeOverlay(VEHICLES_OVERLAY)
        }
    }
    LaunchedEffect(map, drawing, reduced) {
        if (drawing == null || !any) return@LaunchedEffect
        var positions: Map<String, Coordinates> = emptyMap()
        var turn = mapTurn(state)
        fun show(now: Long) {
            val (wedges, badges) = things(positions, drawing, now, turn)
            map.setOverlay("$VEHICLES_OVERLAY-headings", wedges.toString())
            map.setOverlay(VEHICLES_OVERLAY, badges.toString())
        }
        coroutineScope {
            launch {
                snapshotFlow { mapTurn(state) }.collect {
                    if (it == turn) return@collect
                    turn = it
                    show(System.currentTimeMillis())
                }
            }
            tracks.glide(drawing, service, reduced, GLIDE_STEP_MS) { now, time ->
                positions = now
                show(time)
            }
        }
    }
}

private fun mapTurn(state: MapCanvasState) = (state.bearing / HEADING_STEP).roundToInt() * HEADING_STEP

/** Which way a [heading] points on the screen of a map turned by [turn], in steps. */
internal fun headingStep(heading: Double, turn: Int): Int = ((heading - turn) / HEADING_STEP).roundToInt().mod(360 / HEADING_STEP) * HEADING_STEP

private fun Bitmap.turned(degrees: Int): Bitmap =
    if (degrees == 0) this else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

private fun vehicleLook(order: Int) = look(order) {
    putJsonObject("points") {
        put("icon", get("picture"))
        put("opacity", get("opacity"))
        put("size", get("size"))
        put("whenCrowded", "show")
    }
}
