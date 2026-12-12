package app.parchment.wear.components.map

import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.Viewport
import app.parchment.lib.map.fitCamera
import app.parchment.types.Coordinates

/** A pin on the map: a place with its icon in its colour, or a friend with their picture (exception E4). */
data class MapPin(val id: String, val name: String, val lat: Double, val lng: Double, val kind: String? = null, val colour: String? = null, val avatarKey: String? = null)

/**
 * What a map shows and where it opens (31i *The map screen*): [focus] centres on that pin with it selected; a
 * [route] frames the route; neither follows the user.
 */
data class MapContent(
    val pins: List<MapPin> = emptyList(),
    val route: List<List<Double>> = emptyList(),
    val focus: String? = null,
    val follow: Boolean = focus == null && route.isEmpty() && pins.isEmpty(),
) {
    fun initialCamera(viewport: Viewport, paddingPx: Double): MapCamera? {
        pins.firstOrNull { it.id == focus }?.let { return MapCamera.centredOn(it.lat, it.lng, FOCUS_ZOOM) }
        val points = route.map { Coordinates(it[1], it[0]) } + pins.map { Coordinates(it.lat, it.lng) }
        return fitCamera(points, viewport, paddingPx, maxZoom = FOCUS_ZOOM)
    }

    companion object {
        const val FOCUS_ZOOM = 16.0
    }
}
