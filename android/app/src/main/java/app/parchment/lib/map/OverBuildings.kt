package app.parchment.lib.map

import app.parchment.types.Coordinates

// The web's lib/map-elevation/over-buildings.ts: lines the user draws, kept above the 3D buildings.

const val GROUND_PROFILE_PROPERTY = "groundProfile"

/**
 * The style properties that lift a line layer over the buildings: the fork drapes a flat line beneath them over
 * terrain, but draws one with an elevation profile in 3D, and with no depth occlusion, over them.
 */
const val OVER_BUILDINGS_PROPERTIES =
    """{"layout":{"line-elevation-profile":["coalesce",["get","$GROUND_PROFILE_PROPERTY"],""]},"paint":{"line-depth-occlusion-factor":0}}"""

/** One run per line at ground level, in 1e-7 degree deltas after the first point; lines with no length are skipped. */
fun groundProfile(lines: List<List<Coordinates>>): String = lines.mapNotNull { line ->
    if (line.size < 2) return@mapNotNull null
    var lng = 0L
    var lat = 0L
    "~" + line.joinToString(",") { point ->
        val nextLng = Math.round(point.lng * 1e7)
        val nextLat = Math.round(point.lat * 1e7)
        "${nextLng - lng},${nextLat - lat},0".also {
            lng = nextLng
            lat = nextLat
        }
    }
}.joinToString(";")
