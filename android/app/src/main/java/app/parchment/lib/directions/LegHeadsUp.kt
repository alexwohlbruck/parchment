package app.parchment.lib.directions

import app.parchment.lib.guidance.MIN_DISMOUNT_METERS

// The web's lib/directions/leg-heads-up.ts: what a leg's card warns about, by how the traveller moves.

private val HEADS_UP = mapOf(
    "walking" to setOf("steps", "no_sidewalk", "unlit", "uncontrolled_crossing", "rail_crossing", "ford", "flood_prone", "steep_grade", "hazard"),
    "cycling" to setOf(
        "dismount", "steep_grade", "rail_crossing", "tram_tracks", "tram_crossing", "rough_surface", "bike_lane_end", "steps", "ford", "unlit", "hazard",
    ),
    "driving" to setOf("toll", "ferry", "low_clearance", "ford", "movable_bridge", "flood_prone", "icy_bridge", "school_zone", "hazard"),
)

private val SEVERITY = mapOf("high" to 0, "medium" to 1, "low" to 2)

private fun rank(severity: String) = SEVERITY[severity] ?: 1

data class HeadsUp(val kind: String, /** Metres into the leg of the first one. */ val at: Double, val count: Int, val severity: String)

private fun RouteHazard.pushed() = (endDistance ?: startDistance) - startDistance

/** Every hazard on a leg of [mode] worth warning about, in route order. */
fun headsUpHazards(mode: String, hazards: List<RouteHazard>): List<RouteHazard> {
    val kinds = HEADS_UP[canonicalMode(mode)].orEmpty()
    return hazards.filter { it.kind in kinds && (it.kind != "dismount" || it.pushed() >= MIN_DISMOUNT_METERS) }
}

/** The same, one per kind, most severe first then nearest. */
fun legHeadsUp(mode: String, hazards: List<RouteHazard>): List<HeadsUp> {
    val byKind = linkedMapOf<String, HeadsUp>()
    for (hazard in headsUpHazards(mode, hazards)) {
        val seen = byKind[hazard.kind]
        byKind[hazard.kind] = if (seen == null) {
            HeadsUp(hazard.kind, hazard.startDistance, 1, hazard.severity)
        } else {
            seen.copy(count = seen.count + 1, severity = if (rank(hazard.severity) < rank(seen.severity)) hazard.severity else seen.severity)
        }
    }
    return byKind.values.sortedWith(compareBy<HeadsUp> { rank(it.severity) }.thenBy { it.at })
}
