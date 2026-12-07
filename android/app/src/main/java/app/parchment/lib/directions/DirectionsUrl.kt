package app.parchment.lib.directions

import app.parchment.router.DirectionsQuery
import java.util.Locale
import kotlin.math.abs

// The web's lib/directions/directions-url.ts: directions state ⇄ the link's query, so a link reproduces the search.

data class DirectionsUrlWaypoint(val lat: Double, val lng: Double, val label: String? = null, val id: String? = null)

data class DirectionsUrlState(
    val waypoints: List<DirectionsUrlWaypoint>,
    val mode: String? = null,
    val sort: String? = null,
    val depart: String? = null,
)

/** The place id worth putting in a link: one that names its source, never a local one. */
fun shareableWaypointId(id: String?): String? =
    id?.takeIf { it.contains('/') && !it.startsWith(SHARED_WAYPOINT_PREFIX) }

const val SHARED_WAYPOINT_PREFIX = "shared-wp-"

fun serializeDirectionsQuery(state: DirectionsUrlState): DirectionsQuery {
    val wp = state.waypoints.map { w ->
        val base = "${w.lat.fixed()},${w.lng.fixed()}"
        if (w.label.isNullOrEmpty()) base else "$base,${w.label}"
    }
    val wpid = if (state.waypoints.any { it.id != null }) state.waypoints.map { it.id.orEmpty() } else emptyList()
    return DirectionsQuery(wp, wpid, state.mode, state.sort, state.depart)
}

/** Null when the query carries no valid stop. A malformed `wp` is skipped but keeps its `wpid` slot. */
fun parseDirectionsQuery(query: DirectionsQuery): DirectionsUrlState? {
    val waypoints = query.wp.mapIndexedNotNull { i, raw ->
        val parts = raw.split(',')
        val lat = parts.getOrNull(0)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapIndexedNotNull null
        val lng = parts.getOrNull(1)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapIndexedNotNull null
        if (abs(lat) > 90 || abs(lng) > 180) return@mapIndexedNotNull null
        val label = parts.drop(2).joinToString(",").trim().ifEmpty { null }
        DirectionsUrlWaypoint(lat, lng, label, query.wpid.getOrNull(i)?.trim()?.ifEmpty { null })
    }
    if (waypoints.isEmpty()) return null
    return DirectionsUrlState(waypoints, query.mode, query.sort, query.depart)
}

private fun Double.fixed() = String.format(Locale.ROOT, "%.6f", this)
