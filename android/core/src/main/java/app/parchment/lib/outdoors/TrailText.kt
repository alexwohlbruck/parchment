package app.parchment.lib.outdoors

import app.parchment.lib.units.formatDistance
import app.parchment.lib.units.formatElevation
import app.parchment.types.TrailSummary

/** *4.2 km · ↑ 320 m*: a trail's length and climb, or null when neither is known. */
fun trailText(trail: TrailSummary, metric: Boolean): String? =
    listOfNotNull(trail.length?.let { formatDistance(it, metric) }, trail.ascent?.let { "↑ ${formatElevation(it, metric)}" })
        .joinToString(" · ").ifEmpty { null }
