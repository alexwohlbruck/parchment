// The plan view: looking straight down, the map flattens to an orthographic drawing.
// MapLibre has no orthographic camera, so a very narrow field of view stands in for one.
package app.parchment.lib.map.camera

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

/** How close to flat still counts as top-down: below any pitch a user can perceive. */
private const val TOP_DOWN_EPSILON = 0.001

/** Narrow enough to be indistinguishable from a true orthographic camera. */
const val ORTHO_FOV = 0.5

/** The plan view's clip planes, as multiples of the camera's distance to the map: a thin slab around the map plane. */
private const val ORTHO_NEAR = 0.5
private const val ORTHO_FAR = 2.0

/** The zoom at which MapLibre's globe has finished easing into a flat Mercator map. */
private const val GLOBE_FLATTENS_AT = 12.0

/** Below this the sphere's edge can be on screen and it reads as a disc. */
private const val SPHERE_READS_AS_OBJECT = 6.0

/** Degrees of pitch over which the plan-view roof outline fades out. */
private const val ROOF_EDGE_FADE_PITCH = 8.0

/** The building footprint outline that stands in for the roofline when flat on. */
const val BUILDING_ROOF_EDGE_LAYER = "Building roof edge"

data class ClipPlanes(val nearZ: Double, val farZ: Double)

fun globeRendersAt(globeProjection: Boolean, zoom: Double): Boolean =
    globeProjection && zoom < GLOBE_FLATTENS_AT

fun sphereVisibleAt(globeProjection: Boolean, zoom: Double): Boolean =
    globeProjection && zoom < SPHERE_READS_AS_OBJECT

/** Flat on, on a flat map. Any pitch gets the perspective camera back; so does the globe. */
fun isTopDown(pitch: Double, globeRendering: Boolean): Boolean =
    !globeRendering && abs(pitch) < TOP_DOWN_EPSILON

/** Near and far planes for the plan view, closed in around the map from where the narrow field of view puts the camera. */
fun planClipPlanes(fovDegrees: Double, viewHeight: Double): ClipPlanes {
    val distance = viewHeight / 2 / tan(fovDegrees * PI / 180 / 2)
    return ClipPlanes(nearZ = distance * ORTHO_NEAR, farZ = distance * ORTHO_FAR)
}

/** The building footprint outline's opacity: full when flat on, gone by a few degrees of pitch. To two decimals. */
fun roofEdgeOpacity(pitch: Double): Double =
    ((1 - min(abs(pitch) / ROOF_EDGE_FADE_PITCH, 1.0)) * 100).roundToInt() / 100.0
