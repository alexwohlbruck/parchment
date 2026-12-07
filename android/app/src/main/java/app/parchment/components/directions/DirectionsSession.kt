package app.parchment.components.directions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.DirectionsDrawing
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.StopMark
import app.parchment.lib.directions.StopSegment
import app.parchment.lib.directions.isCurrentLocation
import app.parchment.lib.directions.legDetail
import app.parchment.lib.directions.placeRecord
import app.parchment.lib.directions.tripPlaceStops
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.search.getSearchResultName
import app.parchment.router.AppNavigator
import app.parchment.router.Route
import app.parchment.stores.directions.DirectionsState

/**
 * Draws the chosen trip, its stops and the stops the plan made while Directions or a trip page is open, and clears both, with the stops and trips,
 * once anything else is (`clearTrip` on leaving Directions for anywhere but a trip page).
 */
@Composable
fun DirectionsSession(canvas: MapCanvasState, navigator: AppNavigator) {
    val store = LocalAppContainer.current.directionsStore
    val state by store.state.collectAsStateWithLifecycle()
    val top = navigator.contentStack.lastOrNull()
    val guiding = navigator.backStack.last().let { it == Route.Guidance || it == Route.RoutePreview }
    val active = top is Route.Directions || top is Route.Trip || guiding
    LaunchedEffect(active) {
        if (!active) store.clearTrip()
    }
    val stopLabel = rememberTranslate()("directions.waypointName.stop")
    val drawing = remember(active, guiding, state.waypoints, state.trips, state.selectedTripId, state.openedTrip, stopLabel) {
        if (active && !guiding) directionsDrawing(state, stopLabel) else null
    }
    LaunchedEffect(drawing) { canvas.directions = drawing }
}

/**
 * Each filled stop under the name its plan gave it; a From with no place of its own draws the plain ring. The stops the
 * drawn trip makes on the traveller's behalf follow, under their own labels.
 */
private fun directionsDrawing(state: DirectionsState, stopLabel: String): DirectionsDrawing {
    val planned = state.trips?.waypoints
    val stops = state.waypoints.mapIndexedNotNull { index, wp ->
        val point = wp.point ?: return@mapIndexedNotNull null
        val label = planned?.getOrNull(index)?.takeIf { it.coordinate == point }?.name?.ifEmpty { null }
            ?: wp.place?.takeIf { !it.name?.value.isNullOrEmpty() }?.let(::getSearchResultName).orEmpty()
        StopMark(index, point, wp.place.takeUnless { wp.isCurrentLocation }, label, plain = index == 0 && (wp.place == null || wp.isCurrentLocation))
    }
    val trip = state.drawnTrip
    val placeStops = tripPlaceStops(trip?.segments?.map { StopSegment(legDetail(it).end, it.endTime) }, stopLabel).map { stop ->
        StopMark(-1 - stop.segmentIndex, stop.point, stop.placeRecord(), stop.label, plain = false, draggable = false)
    }
    return DirectionsDrawing(trip, stops + placeStops)
}
