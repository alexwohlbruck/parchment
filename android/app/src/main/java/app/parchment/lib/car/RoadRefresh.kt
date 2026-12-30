package app.parchment.lib.car

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates

/** Read near the first fix, then every 120 m or five seconds. Give loading tiles two quick retries. */
internal class RoadRefresh {
    private var last: Coordinates? = null
    private var readAt = 0L
    private var retries = 0
    var revision = 0
        private set

    fun due(at: Coordinates, nowMs: Long, empty: Boolean): Boolean {
        val moved = last?.let { distanceMeters(it, at) >= 120.0 } ?: true
        // A coarse parent tile can have major roads while finer street and one-way detail loads.
        val retry = revision in 1..2 || (empty && retries < 2)
        if (!moved && nowMs - readAt < (if (retry) 1_000L else 5_000L)) return false
        retries = if (moved || !empty) 0 else retries + 1
        readAt = nowMs
        revision++
        last = at
        return true
    }
}
