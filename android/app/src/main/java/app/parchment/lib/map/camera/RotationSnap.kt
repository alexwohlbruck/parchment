package app.parchment.lib.map.camera

import app.parchment.lib.geo.GRID_SNAP_THRESHOLD_DEG
import app.parchment.lib.geo.GridSnapMode
import app.parchment.lib.geo.GriddedCity
import app.parchment.lib.geo.angularDistanceDeg
import app.parchment.lib.geo.findGriddedCity
import app.parchment.lib.geo.gridOrientations

/**
 * The bearing a settled rotation should snap to, or null to leave it: north and/or the local street
 * grid, whichever enabled target is nearest, when within the threshold and not already aligned.
 */
fun rotationSnapBearing(
    bearing: Double,
    lat: Double?,
    lng: Double?,
    northUpSnap: Boolean,
    gridSnapMode: GridSnapMode,
    cities: List<GriddedCity>,
): Double? {
    val targets = buildList {
        if (northUpSnap) add(0.0)
        if (gridSnapMode != GridSnapMode.Off && lat != null && lng != null) {
            findGriddedCity(lat, lng, cities)?.let { addAll(gridOrientations(it.bearing, gridSnapMode)) }
        }
    }
    val best = targets.minByOrNull { angularDistanceDeg(bearing, it) } ?: return null
    val delta = angularDistanceDeg(bearing, best)
    return if (delta > GRID_SNAP_THRESHOLD_DEG || delta < 0.1) null else best
}
