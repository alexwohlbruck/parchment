package app.parchment.components.directions

import androidx.compose.runtime.Composable
import app.parchment.components.map.FrameBounds
import app.parchment.lib.directions.tripsBounds
import app.parchment.types.Coordinates
import app.parchment.types.TripOption

private const val TRIP_FIT_MAX_ZOOM = 19.0
private const val TRIP_FIT_DURATION_MS = 1_000

/**
 * Frames [trip] and [stops] above the sheet each time [key] changes, unless the map already shows them filling half of it
 * (`showTrips`).
 */
@Composable
fun FrameTrip(key: Any?, trip: () -> TripOption?, stops: () -> List<Coordinates>) {
    FrameBounds(key, TRIP_FIT_MAX_ZOOM, TRIP_FIT_DURATION_MS, fill = 0.5) {
        trip()?.let { current -> tripsBounds(current.segments.map { it.geometry }, stops()) }
    }
}
