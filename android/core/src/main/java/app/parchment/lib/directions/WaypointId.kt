package app.parchment.lib.directions

/** The place id worth putting in a link: one that names its source, never a local one. */
fun shareableWaypointId(id: String?): String? =
    id?.takeIf { it.contains('/') && !it.startsWith(SHARED_WAYPOINT_PREFIX) }

const val SHARED_WAYPOINT_PREFIX = "shared-wp-"
