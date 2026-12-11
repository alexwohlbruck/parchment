package app.parchment.lib.guidance.instructions

import app.parchment.lib.guidance.MIN_DISMOUNT_METERS
import app.parchment.lib.guidance.NavEdge
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.runAround
import app.parchment.lib.guidance.verticalAt

// The web's lib/guidance/instructions/dismount.ts: where a rider gets off and pushes, and for how far.

private val CYCLING = setOf("cycling", "biking")
private val CROSSWALKS = setOf("marked", "unmarked", "traffic_signals", "uncontrolled")

private fun placeOf(edge: NavEdge): DismountPlace = when {
    edge.roadClass == "steps" -> DismountPlace.Stairs
    edge.roadClass == "pedestrian" -> DismountPlace.Plaza
    edge.roadEnvironment == "bridge" -> DismountPlace.Bridge
    edge.crossing?.lowercase() in CROSSWALKS -> DismountPlace.Crosswalk
    edge.inPark == true -> DismountPlace.Park
    !edge.streetName.isNullOrEmpty() -> DismountPlace.Sidewalk
    else -> DismountPlace.Path
}

/** The push that starts within `[from, to]`: up the stairs if it has any, else through whatever most of it is. */
fun dismountAt(route: NavRoute, from: Double, to: Double): Dismount? {
    val edges = route.edges
    val i = edges.indexOfFirst { it.getOffBike == true && it.startDistance >= from && it.startDistance <= to }
    if (i < 0 || route.segments.getOrNull(edges[i].segmentIndex)?.mode !in CYCLING) return null
    val (first, last) = runAround(edges, i) { it.getOffBike == true }
    if (first < i) return null
    val run = edges.subList(first, last + 1)
    val meters = run.last().endDistance - run.first().startDistance
    val lengths = linkedMapOf<DismountPlace, Double>()
    for (e in run) lengths[placeOf(e)] = (lengths[placeOf(e)] ?: 0.0) + e.endDistance - e.startDistance
    if (DismountPlace.Stairs in lengths) {
        return Dismount(DismountPlace.Stairs, meters, verticalAt(route, run.first().startDistance, run.last().endDistance)?.direction)
    }
    if (meters < MIN_DISMOUNT_METERS) return null
    val place = lengths.entries.reduce { a, b -> if (b.value > a.value) b else a }.key
    return Dismount(place, meters)
}
