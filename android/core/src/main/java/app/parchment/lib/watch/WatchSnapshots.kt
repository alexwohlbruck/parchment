package app.parchment.lib.watch

import kotlinx.serialization.Serializable

/**
 * A map the phone draws for the watch (*Map rendering*): a route, or a point at a zoom, at the watch's own pixel size.
 * Points are `[lng, lat]`, as GeoJSON has them.
 */
@Serializable
data class WatchSnapshotRequest(
    val key: String,
    val widthPx: Int,
    val heightPx: Int,
    val round: Boolean,
    val route: List<List<Double>> = emptyList(),
    val centre: List<Double>? = null,
    val zoom: Double? = null,
    /** A friend's handle, whose avatar the phone pins at [centre]. */
    val friend: String? = null,
)

object WatchSnapshotKeys {
    const val GUIDANCE = "guidance"
    fun route(placeId: String, mode: String) = "route-$placeId-$mode"
    fun friend(handle: String) = "friend-$handle"
}

/** At most this many points cross the link for a route; a watch-sized map can't show more. */
const val SNAPSHOT_MAX_POINTS = 200

/** Every nth point of [points], always keeping the last, so a long route fits a phone-link message. */
fun thinLine(points: List<List<Double>>, max: Int = SNAPSHOT_MAX_POINTS): List<List<Double>> {
    if (points.size <= max) return points
    val stride = Math.ceil(points.size / (max - 1).toDouble()).toInt()
    val kept = points.filterIndexed { i, _ -> i % stride == 0 }
    return if ((points.size - 1) % stride == 0) kept else kept + listOf(points.last())
}
