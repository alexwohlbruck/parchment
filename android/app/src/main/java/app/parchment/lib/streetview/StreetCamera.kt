package app.parchment.lib.streetview

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

// The camera maths of mapillary-js 4.1.2 (MIT): `RenderCamera`'s zoom, `Transform`'s rotation and the spherical,
// perspective_distorted and fisheye fragment shaders, which the panorama renderer runs per pixel. The world is
// local east-north-up; a camera is OpenSfM's x right, y down, z forward.

/** A 3-vector. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    val length get() = sqrt(x * x + y * y + z * z)
}

/** A row-major 3×3 rotation, world to camera. */
class Rotation(val m: DoubleArray) {
    fun apply(v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )

    /** The world direction a camera ray points in (the transpose). */
    fun inverse(v: Vec3) = Vec3(
        m[0] * v.x + m[3] * v.y + m[6] * v.z,
        m[1] * v.x + m[4] * v.y + m[7] * v.z,
        m[2] * v.x + m[5] * v.y + m[8] * v.z,
    )

    companion object {
        /** `computed_rotation`: an angle-axis vector, by Rodrigues' formula. */
        fun angleAxis(r: List<Double>): Rotation {
            val angle = sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2])
            if (angle < 1e-12) return Rotation(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))
            val (x, y, z) = Triple(r[0] / angle, r[1] / angle, r[2] / angle)
            val c = cos(angle)
            val s = sin(angle)
            val t = 1 - c
            return Rotation(
                doubleArrayOf(
                    t * x * x + c, t * x * y - s * z, t * x * z + s * y,
                    t * x * y + s * z, t * y * y + c, t * y * z - s * x,
                    t * x * z - s * y, t * y * z + s * x, t * z * z + c,
                ),
            )
        }

        /** A level camera facing [compass] degrees clockwise from north, for images with no computed rotation. */
        fun compass(compass: Double): Rotation {
            val h = Math.toRadians(compass)
            // Rows are the camera's right, down and forward axes in world coordinates.
            return Rotation(doubleArrayOf(cos(h), -sin(h), 0.0, 0.0, 0.0, -1.0, sin(h), cos(h), 0.0))
        }
    }
}

/** How Mapillary captured an image, which decides how a view ray finds its pixel. */
enum class CameraType {
    Spherical, Perspective, Fisheye;

    companion object {
        fun of(type: String?) = when (type) {
            "spherical", "equirectangular" -> Spherical
            "fisheye" -> Fisheye
            else -> Perspective
        }
    }
}

/** An image's camera model: its projection, `camera_parameters` and pixel size. */
data class CameraModel(val type: CameraType, val focal: Double, val k1: Double, val k2: Double, val width: Int, val height: Int) {
    /** OpenSfM normalises by the longer side. */
    val scaleX get() = max(width, height).toDouble() / width.coerceAtLeast(1)
    val scaleY get() = max(width, height).toDouble() / height.coerceAtLeast(1)

    /** Past this radius (θ for a fisheye) the distortion polynomial folds back on itself (`Transform._getRadialPeak`); 0 for none. */
    val radialPeak: Double get() {
        val a = 5 * k2
        val b = 3 * k1
        val root = if (a == 0.0) {
            if (b < 0) -1 / b else return 0.0
        } else {
            val d = b * b - 4 * a
            if (d < 0) return 0.0
            listOf((-b - sqrt(d)) / (2 * a), (-b + sqrt(d)) / (2 * a)).filter { it > 0 }.minOrNull() ?: return 0.0
        }
        return sqrt(root)
    }

    /** The texture coordinate (top-left origin) a camera ray lands on, or null outside the frame. */
    fun project(c: Vec3): Pair<Double, Double>? = when (type) {
        CameraType.Spherical -> {
            val lon = atan2(c.x, c.z)
            val lat = asin((-c.y / c.length).coerceIn(-1.0, 1.0))
            (0.5 + lon / (2 * PI)) to (0.5 - lat / PI)
        }
        CameraType.Perspective -> {
            if (c.z <= 0) null else {
                val x = c.x / c.z
                val y = c.y / c.z
                var r2 = x * x + y * y
                val peak = radialPeak
                if (peak > 0 && r2 > peak * peak) r2 = peak * peak
                val d = 1 + k1 * r2 + k2 * r2 * r2
                frame(scaleX * focal * d * x + 0.5, scaleY * focal * d * y + 0.5)
            }
        }
        CameraType.Fisheye -> {
            val r = sqrt(c.x * c.x + c.y * c.y)
            var theta = atan2(r, c.z)
            val peak = radialPeak
            if (peak > 0 && theta > peak) theta = peak
            val t2 = theta * theta
            val thetaD = theta * (1 + t2 * (k1 + t2 * k2))
            val s = if (r < 1e-12) focal else focal * thetaD / r
            frame(scaleX * s * c.x + 0.5, scaleY * s * c.y + 0.5)
        }
    }

    private fun frame(u: Double, v: Double) = if (u in 0.0..1.0 && v in 0.0..1.0) u to v else null

    /** Half the photo's horizontal and vertical field of view, in degrees, ignoring distortion; 180 for a panorama. */
    val halfFov: Pair<Double, Double> get() = when (type) {
        CameraType.Spherical -> 180.0 to 90.0
        else -> Math.toDegrees(atan(0.5 / (scaleX * focal))) to Math.toDegrees(atan(0.5 / (scaleY * focal)))
    }
}

/** The view: world heading (clockwise from north) and pitch (up positive) in degrees, and the zoom level. */
data class StreetView(val heading: Double, val pitch: Double, val zoom: Double)

const val MAX_ZOOM = 3.0
const val MAX_PITCH = 85.0

/** `RenderCamera`: the vertical field of view at a zoom level, 60° at rest. */
fun verticalFov(zoom: Double): Double = Math.toDegrees(2 * atan(tan(Math.toRadians(30.0)) / 2.0.pow(zoom)))

/** The zoom level a vertical field of view is, clamped to 0…[MAX_ZOOM]. */
fun zoomForFov(fov: Double): Double = (kotlin.math.ln(tan(Math.toRadians(30.0)) / tan(Math.toRadians(fov / 2))) / kotlin.math.ln(2.0)).coerceIn(0.0, MAX_ZOOM)

/** The horizontal field of view of a viewport [aspect] (width / height) at a vertical one, in degrees. */
fun horizontalFov(verticalFov: Double, aspect: Double): Double = Math.toDegrees(2 * atan(tan(Math.toRadians(verticalFov / 2)) * aspect))

/** The world direction through a viewport point at normalised [ndcX] (right +1) and [ndcY] (up +1). */
fun viewRay(view: StreetView, aspect: Double, ndcX: Double, ndcY: Double): Vec3 {
    val h = Math.toRadians(view.heading)
    val p = Math.toRadians(view.pitch)
    val forward = Vec3(sin(h) * cos(p), cos(h) * cos(p), sin(p))
    val right = Vec3(cos(h), -sin(h), 0.0)
    val up = Vec3(-sin(h) * sin(p), -cos(h) * sin(p), cos(p))
    val tanV = tan(Math.toRadians(verticalFov(view.zoom) / 2))
    return forward + right * (ndcX * tanV * aspect) + up * (ndcY * tanV)
}

/** A world direction's heading (clockwise from north) and pitch, in degrees. */
fun headingPitch(d: Vec3): Pair<Double, Double> =
    ((Math.toDegrees(atan2(d.x, d.y)) + 360) % 360) to Math.toDegrees(asin((d.z / d.length).coerceIn(-1.0, 1.0)))

/** Signed degrees from [from] to [to], in (-180, 180]. */
fun angleDelta(from: Double, to: Double): Double {
    val d = ((to - from) % 360 + 540) % 360 - 180
    return if (d == -180.0) 180.0 else d
}

/**
 * The view kept inside a photo's frame where it can: pitch within ±[MAX_PITCH], and on a photo, heading and pitch
 * no further from the photo's own than leaves the view inside it. [ownHeading] is the photo's world heading.
 */
fun clampView(view: StreetView, model: CameraModel, ownHeading: Double, aspect: Double): StreetView {
    val zoom = view.zoom.coerceIn(0.0, MAX_ZOOM)
    if (model.type == CameraType.Spherical) return view.copy(heading = (view.heading % 360 + 360) % 360, pitch = view.pitch.coerceIn(-MAX_PITCH, MAX_PITCH), zoom = zoom)
    val (photoH, photoV) = model.halfFov
    val viewV = verticalFov(zoom) / 2
    val viewH = horizontalFov(verticalFov(zoom), aspect) / 2
    val spanH = (photoH - viewH).coerceAtLeast(0.0)
    val spanV = (photoV - viewV).coerceAtLeast(0.0)
    val heading = ownHeading + angleDelta(ownHeading, view.heading).coerceIn(-spanH, spanH)
    return StreetView((heading % 360 + 360) % 360, view.pitch.coerceIn(-minOf(spanV, MAX_PITCH), minOf(spanV, MAX_PITCH)), zoom)
}

private val HEADINGS = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")

/** The eight-point heading word a world heading rounds to (`guidance.voice.headings.*`). */
fun headingWord(heading: Double): String = HEADINGS[(((heading % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]
