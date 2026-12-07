package app.parchment.lib.guidance

import app.parchment.lib.geo.boundsOfPoints
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import kotlin.math.max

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
