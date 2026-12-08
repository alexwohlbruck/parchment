package app.parchment.lib.streetview

import app.parchment.types.Coordinates
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// The web's lib/street-view/pegman.ts: the street view's position and view cone on the map.

/** Where street view stands and looks: [bearing] is the view's world heading, [fov] its horizontal field of view, in degrees. */
data class Pegman(val position: Coordinates, val bearing: Double, val fov: Double)

/** The cone's reach, as an angle of the earth's arc in radians: about 64 m. */
private const val CONE_RADIUS = 0.00001
private const val CONE_STEPS = 16

/** `getDestinationPoint`: the point [radius] radians of arc from [center] along [bearing] degrees. */
fun destinationPoint(center: Coordinates, radius: Double, bearing: Double): Coordinates {
    val b = Math.toRadians(bearing)
    val lat1 = Math.toRadians(center.lat)
    val lng1 = Math.toRadians(center.lng)
    val lat2 = asin(sin(lat1) * cos(radius) + cos(lat1) * sin(radius) * cos(b))
    val lng2 = lng1 + atan2(sin(b) * sin(radius) * cos(lat1), cos(radius) - sin(lat1) * sin(lat2))
    return Coordinates(Math.toDegrees(lat2), Math.toDegrees(lng2))
}

/** `updatePegmanData`'s cone: the position, 17 points on the arc across [Pegman.fov], and the position again. */
fun pegmanCone(pegman: Pegman): List<Coordinates> {
    val start = pegman.bearing - pegman.fov / 2
    val arc = (0..CONE_STEPS).map { i -> destinationPoint(pegman.position, CONE_RADIUS, start + i * pegman.fov / CONE_STEPS) }
    return listOf(pegman.position) + arc + pegman.position
}
