package app.parchment.lib.widgets

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan
import kotlinx.serialization.Serializable

/** The view a map snapshot was drawn at, so overlays land on it: Web Mercator with MapLibre's 512-unit tiles. Size in dp. */
@Serializable
data class MapFrame(val lat: Double, val lng: Double, val zoom: Double, val width: Double, val height: Double) {
    val center get() = Coordinates(lat, lng)

    /** Where [point] falls as fractions of the width and height; outside 0..1 when off the map. */
    fun position(point: Coordinates): Pair<Double, Double> {
        val size = 512 * 2.0.pow(zoom)
        val (px, py) = world(point, size)
        val (cx, cy) = world(center, size)
        return (px - cx) / width + 0.5 to (py - cy) / height + 0.5
    }

    fun contains(point: Coordinates, margin: Double = 0.06): Boolean =
        position(point).let { (x, y) -> x in margin..(1 - margin) && y in margin..(1 - margin) }

    private fun world(point: Coordinates, size: Double): Pair<Double, Double> {
        val lat = point.lat.coerceIn(-85.05112878, 85.05112878) * PI / 180
        return (point.lng + 180) / 360 * size to (1 - ln(tan(lat) + 1 / cos(lat)) / PI) / 2 * size
    }
}

/** A map snapshot drawn for Around you: its file and the view it shows. */
@Serializable
data class MapSnapshotInfo(val file: String, val frame: MapFrame, val drawnAtMs: Long)

/** Widget sizes the snapshots are drawn for, in dp, at the zoom each reads best. */
val AROUND_YOU_SIZES = listOf(Triple("small", 180.0 to 196.0, 14.0), Triple("medium", 372.0 to 196.0, 14.0), Triple("large", 372.0 to 404.0, 14.5))
private const val REDRAW_DISTANCE_M = 250.0
private const val REDRAW_AFTER_MS = 6 * 3_600_000L

fun mapSnapshotKey(family: String, dark: Boolean) = "$family-${if (dark) "dark" else "light"}"

/** Moved far enough, or long enough since, the snapshot is drawn again. */
fun needsRedraw(snapshot: MapSnapshotInfo?, here: Coordinates, nowMs: Long): Boolean =
    snapshot == null || distanceMeters(snapshot.frame.center, here) > REDRAW_DISTANCE_M || nowMs - snapshot.drawnAtMs > REDRAW_AFTER_MS
