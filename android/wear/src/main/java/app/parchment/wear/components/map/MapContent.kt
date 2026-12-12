package app.parchment.wear.components.map

import app.parchment.lib.map.GeoBounds
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.Viewport
import app.parchment.lib.map.fitCamera
import app.parchment.types.Coordinates

/** A pin on the map: a place with its icon in its colour, or a friend with their picture (exception E4). */
data class MapPin(val id: String, val name: String, val lat: Double, val lng: Double, val kind: String? = null, val colour: String? = null, val avatarKey: String? = null)

/**
 * What a map shows and where it opens (31i *The map screen*): [focus] centres on that pin with it selected; a
 * [route] frames the route, a [frame] an offline area; none of them follows the user.
 */
data class MapContent(
    val pins: List<MapPin> = emptyList(),
    val route: List<List<Double>> = emptyList(),
    val focus: String? = null,
    val frame: GeoBounds? = null,
    val follow: Boolean = focus == null && route.isEmpty() && pins.isEmpty() && frame == null,
) {
    fun initialCamera(viewport: Viewport, paddingPx: Double): WorldCamera? {
        pins.firstOrNull { it.id == focus }?.let { return WorldCamera.centredOn(it.lat, it.lng, FOCUS_ZOOM) }
        val framed = frame?.let { listOf(Coordinates(it.south, it.west), Coordinates(it.north, it.east)) }.orEmpty()
        val points = route.map { Coordinates(it[1], it[0]) } + pins.map { Coordinates(it.lat, it.lng) } + framed
        return fitCamera(points, viewport, paddingPx, maxZoom = FOCUS_ZOOM)
    }

    companion object {
        const val FOCUS_ZOOM = 16.0
    }
}
