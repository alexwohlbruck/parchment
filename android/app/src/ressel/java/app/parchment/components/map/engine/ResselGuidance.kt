package app.parchment.components.map.engine

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import app.parchment.components.map.ALTERNATIVE_COLOR
import app.parchment.components.map.ALTERNATIVE_OPACITY
import app.parchment.components.map.GuidanceDrawing
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.directions.segmentColors
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.guidance.VehicleIndicator
import app.parchment.lib.guidance.drawnLine
import app.parchment.lib.guidance.drawnOffsetMeters
import app.parchment.types.Coordinates
import dev.ressel.ResselMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val ROUTE = 1L
private const val ALTERNATIVE = 2L
private const val VEHICLE = 1L
private const val OFF_ROUTE = -1L

/** The app's guidance camera and position sampler stay in charge, as on MapLibre. */
@Composable
internal fun ResselGuidanceEffect(map: ResselMap, state: MapCanvasState, drawing: GuidanceDrawing) {
    val traveller = remember(map) { Traveller(map) }
    DisposableEffect(map, state) {
        map.release()
        map.hidePlace()
        state.isFollowingUser = false
        state.enginePuck = traveller::draw
        onDispose {
            if (state.enginePuck == traveller::draw) state.enginePuck = null
            traveller.clear()
            map.freePlace()
        }
    }

    val route = drawing.route.takeIf { drawing.lineShown && drawnLine(it).points.size >= 2 }
    if (route != null) {
        DisposableEffect(map, route) {
            map.putRoute(ROUTE, guidanceJson(route))
            traveller.hasLine = true
            onDispose {
                traveller.hasLine = false
                map.dropRoute(ROUTE)
            }
        }
        LaunchedEffect(map, route, drawing.travelled) {
            map.setProgress(ROUTE, drawing.travelled.coerceIn(0.0, route.length))
        }
    }
    val alternative = state.alternativeLine
    if (route != null && alternative != null && alternative.size >= 2) {
        DisposableEffect(map, alternative) {
            val line = buildJsonObject {
                put("path", JsonArray(alternative.map(::position)))
                put("opacity", ALTERNATIVE_OPACITY)
                put("order", -1)
                putJsonArray("legs") { add(buildJsonObject { put("color", ALTERNATIVE_COLOR) }) }
            }
            map.putRoute(ALTERNATIVE, line.toString())
            onDispose { map.dropRoute(ALTERNATIVE) }
        }
    }
}

/** Structure and profile distances use the segment's original measure, just like the lane line. */
private fun JsonObject.rebaseStructure(start: Double, length: Double): JsonObject? {
    fun distance(key: String) = (get(key) as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }?.coerceIn(0.0, length)
    val from = distance("startDistance") ?: return null
    val until = distance("endDistance") ?: return null
    if (until <= from) return null
    val rebased = toMutableMap()
    rebased["startDistance"] = JsonPrimitive(start + from)
    rebased["endDistance"] = JsonPrimitive(start + until)
    (get("profile") as? JsonArray)?.let { profile ->
        val samples = profile.mapNotNull { item ->
            val tuple = item as? JsonArray ?: return@mapNotNull null
            val at = (tuple.firstOrNull() as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            if (!at.isFinite() || tuple.size != 3) return@mapNotNull null
            JsonArray(listOf(JsonPrimitive(start + at.coerceIn(from, until)), tuple[1], tuple[2]))
        }
        if (samples.size >= 2) rebased["profile"] = JsonArray(samples) else rebased.remove("profile")
    }
    return JsonObject(rebased)
}

/** Only the route changes this geometry. Progress is a separate distance in metres. */
internal fun guidanceJson(route: NavRoute): String = buildJsonObject {
    val line = drawnLine(route.dividerRoute)
    put("path", JsonArray(line.points.map(::position)))
    put("along", JsonArray(line.cumulative.map { JsonPrimitive(it) }))
    put("beside", drawnOffsetMeters(route))
    // Lane paths already contain the turning arcs. The default 8 m trim can cut across a bike lane or a driveway.
    if (route.laneLine != null) put("corner", 1.0)
    putJsonArray("legs") {
        for (leg in route.segments) {
            val colors = segmentColors(leg.mode, leg.lineColor)
            add(buildJsonObject {
                put("until", leg.endDistance)
                put("color", colors.main)
                put("casing", colors.case)
            })
        }
    }
    putJsonArray("structures") {
        for (leg in route.segments) for (structure in leg.structures) {
            structure.rebaseStructure(leg.startDistance, leg.endDistance - leg.startDistance)?.let { add(it) }
        }
    }
    putJsonArray("levels") {
        for (edge in route.edges) if ((edge.roadEnvironment == "bridge" || edge.roadEnvironment == "tunnel") && edge.endDistance > edge.startDistance) {
            add(buildJsonObject {
                put("from", edge.startDistance)
                put("until", edge.endDistance)
                put("on", if (edge.roadEnvironment == "bridge") "bridge" else "ground")
            })
        }
    }
}.toString()

internal fun PuckState.ridesLine(hasLine: Boolean) = hasLine && snapped && !loose

/** Move the existing marker every frame. Reconfigure it only when the choice or fix quality changes. */
internal class Traveller(private val map: ResselMap) {
    var hasLine = false
    private var current: VehicleChoice? = null
    private var estimated = false

    fun draw(choice: VehicleChoice, puck: PuckState, at: Coordinates, facing: Double?) {
        val route = if (puck.ridesLine(hasLine)) ROUTE else OFF_ROUTE
        val heading = facing ?: puck.bearing
        val arrow = choice.indicator == VehicleIndicator.Arrow
        if (choice != current || (arrow && estimated != puck.estimated)) {
            clear()
            val color = (choice.color.removePrefix("#").toLong(16) shl 8) or 0xffL
            current = choice
            estimated = puck.estimated
            if (arrow) map.showPlace(true, color, WHITE, estimated)
            else {
                map.readyVehicleModel(VEHICLE, choice.indicator.id)
                map.setVehicle(VEHICLE, VEHICLE, color, at.lng, at.lat, heading, route, puck.s)
                return
            }
        }
        if (arrow) map.placePose(at.lng, at.lat, heading, route, puck.s)
        else map.moveVehicle(VEHICLE, at.lng, at.lat, heading, route, puck.s)
    }

    fun clear() {
        val choice = current ?: return
        if (choice.indicator == VehicleIndicator.Arrow) map.hidePlace() else map.dropVehicle(VEHICLE)
        current = null
    }
}
