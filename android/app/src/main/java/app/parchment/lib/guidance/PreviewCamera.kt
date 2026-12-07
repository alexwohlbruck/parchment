package app.parchment.lib.guidance

import app.parchment.lib.geo.boundsOfPoints
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.lib.geo.METERS_PER_DEGREE
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

// The framing maths of the web's composables/guidance/useRoutePreviewCamera.ts: a previewed leg whole, or one
// maneuver seen on approach.

const val PREVIEW_FLY_MS = 900L
private const val STEP_PITCH = 50.0
/** Looks along the approach, so the turn sits ahead of the camera. */
private const val APPROACH_METERS = 25.0

data class PreviewCameraTarget(val center: Coordinates, val zoom: Double, val pitch: Double, val bearing: Double)

/** The bounds to fit, north up and flat; null for a route too short to frame. */
fun previewOverview(route: NavRoute): GeometryBounds? = if (route.points.size < 2) null else boundsOfPoints(route.points)

fun previewFocus(route: NavRoute, step: NavStep): PreviewCameraTarget {
    val s = step.startDistance
    val camera = modeProfile(segmentAt(route, s)?.mode ?: "driving").camera
    return PreviewCameraTarget(
        center = drawnPoint(route, s),
        zoom = camera.maxZoom - 0.5,
        pitch = STEP_PITCH * camera.pitchScale,
        bearing = smoothedBearingAt(drawnLine(route), max(0.0, s - APPROACH_METERS), APPROACH_METERS),
    )
}

/** The closest flat, north-up view that holds [bounds] in a [width] × [height] window, [margin] in from each edge. */
fun fitFlat(bounds: GeometryBounds, width: Double, height: Double, margin: Double = 32.0, maxZoom: Double = 17.0): PreviewCameraTarget {
    val center = Coordinates((bounds.minLat + bounds.maxLat) / 2, (bounds.minLng + bounds.maxLng) / 2)
    val tall = (bounds.maxLat - bounds.minLat) * METERS_PER_DEGREE
    val wide = (bounds.maxLng - bounds.minLng) * METERS_PER_DEGREE * cos(Math.toRadians(center.lat))
    val zoom = min(
        zoomForGroundSpan(max(tall, MIN_FIT_METERS), height - 2 * margin, center.lat, 0.0),
        zoomForGroundSpan(max(wide, MIN_FIT_METERS), width - 2 * margin, center.lat, 0.0),
    )
    return PreviewCameraTarget(center, min(zoom, maxZoom), 0.0, 0.0)
}

private const val MIN_FIT_METERS = 50.0
