package app.parchment.wear.lib.guidance

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import app.parchment.lib.guidance.BearingMode
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.DEFAULT_CAMERA_TUNING
import app.parchment.lib.guidance.FramingInput
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.frameCamera
import app.parchment.lib.guidance.modeProfile
import app.parchment.lib.guidance.puckFocal
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.guidance.zoomForGroundSpan

/** The watch's guidance views: following heading up or north up, as the phone's camera button offers on a flat map. */
val WATCH_CAMERA_MODES = listOf(CameraMode.HeadingUp, CameraMode.NorthUp)

/** The guidance map's camera: the dot at [lat], [lng], [focal] of the way down the screen, in the engine's zoom. */
data class GuideCamera(val lat: Double, val lng: Double, val zoom: Double, val bearing: Double, val focal: Double, val heading: Double?)

/** The watch's own trip, framed by the phone's camera: the road ahead sized by speed, turning to look ahead into bends. */
fun localCamera(route: NavRoute, puck: PuckState, mode: CameraMode, visibleHeight: Double): GuideCamera {
    val target = frameCamera(FramingInput(route, puck, mode, BearingMode.LookAhead, travelModeAt(route, puck.s), visibleHeight))
    return GuideCamera(puck.position.lat, puck.position.lng, target.zoom, target.bearing, target.focal, puck.bearing)
}

/** The phone's trip mirrored: the watch has only its own fix and compass, so the view is the mode's nearest. */
fun mirroredCamera(lat: Double, lng: Double, heading: Double?, travelMode: String, mode: CameraMode, visibleHeight: Double): GuideCamera {
    val range = modeProfile(canonicalMode(travelMode)).camera
    val focal = puckFocal(mode, DEFAULT_CAMERA_TUNING, visibleHeight)
    val zoom = zoomForGroundSpan(range.minAhead * 2, visibleHeight * focal, lat, 0.0).coerceIn(range.minZoom, range.maxZoom)
    val bearing = if (mode == CameraMode.NorthUp) 0.0 else heading ?: 0.0
    return GuideCamera(lat, lng, zoom, bearing, focal, heading)
}

/** The route from the point nearest [from] to its end, as `[lng, lat]` points; all of it when [from] is unknown. */
fun routeAhead(route: List<List<Double>>, from: Coordinates?): List<List<Double>> {
    from ?: return route
    val nearest = route.indices.minByOrNull { distanceMeters(from, Coordinates(route[it][1], route[it][0])) } ?: return route
    return listOf(listOf(from.lng, from.lat)) + route.drop(nearest)
}
