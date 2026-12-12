package app.parchment.components.directions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import app.parchment.lib.directions.boxFillsView
import app.parchment.lib.directions.tripsBounds
import app.parchment.router.LocalMapCanvasState
import app.parchment.types.Coordinates
import app.parchment.types.TripOption
import kotlinx.coroutines.flow.first

private const val TRIP_FIT_MAX_ZOOM = 19.0
private const val TRIP_FIT_DURATION_MS = 1_000

/**
 * Frames [trip] and [stops] above the sheet each time [key] changes, unless the map already shows them filling half of it
 * (`showTrips`).
 */
@Composable
fun FrameTrip(key: Any?, trip: () -> TripOption?, stops: () -> List<Coordinates>) {
    val canvas = LocalMapCanvasState.current
    LaunchedEffect(key) {
        val current = trip() ?: return@LaunchedEffect
        val bounds = tripsBounds(current.segments.map { it.geometry }, stops()) ?: return@LaunchedEffect
        snapshotFlow { canvas.framingReady }.first { it }
        // Lets the map take the settled padding first: setting padding cancels a camera animation.
        repeat(2) { withFrameNanos {} }
        val framed = canvas.screenFraming(bounds)?.let { (box, view) -> boxFillsView(box, view) } ?: false
        if (!framed) canvas.fitVisible(bounds, TRIP_FIT_MAX_ZOOM, TRIP_FIT_DURATION_MS)
    }
}
