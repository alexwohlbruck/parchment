package app.parchment.components.transit.vehicles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.VehicleDrawing
import app.parchment.lib.transit.focusedLegs
import app.parchment.lib.transit.routeIdsByFeed
import app.parchment.lib.transit.yourVehicleIds
import app.parchment.types.TimelineSegment

/**
 * Your vehicles on a transit trip (`trip-focus.store.ts`): each leg's lines polled by feed, and only the run each leg
 * rides drawn, full strength, in its leg's colour.
 */
@Composable
fun TripVehicles(segments: List<TimelineSegment>?, canvas: MapCanvasState) {
    val legs = remember(segments) { focusedLegs(segments) }
    val routes = remember(legs) { routeIdsByFeed(legs) }
    val vehicles by rememberLiveVehicles(routes)
    val drawing = remember(legs, vehicles) {
        val yours = yourVehicleIds(legs, vehicles)
        vehicles.filter { it.vehicleId in yours }.takeIf { it.isNotEmpty() }?.let { shown ->
            VehicleDrawing(
                shown.map { v ->
                    val leg = legs.firstOrNull { it.feedId == v.feedId && v.routeId in it.routeIds }
                    val segment = leg?.let { segments?.getOrNull(it.segmentIndex) }
                    v.copy(routeColor = leg?.color ?: v.routeColor, routeType = v.routeType ?: segment?.routeType?.let(::gtfsTypeOf))
                },
            )
        }
    }
    DisposableEffect(drawing) {
        canvas.transitVehicles = drawing
        onDispose { if (canvas.transitVehicles === drawing) canvas.transitVehicles = null }
    }
}

/** A segment's route type, a GTFS number or a planner name, as the GTFS basic type the vehicle glyph reads. */
private fun gtfsTypeOf(type: String): Int? = type.toIntOrNull() ?: when (type) {
    "tram", "cable_tram", "aerial_lift", "funicular" -> 0
    "subway" -> 1
    "rail", "monorail" -> 2
    "ferry" -> 4
    "bus", "trolleybus" -> 3
    else -> null
}
