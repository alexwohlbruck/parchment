package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteInstruction

// The web's lib/guidance/station-steps.ts. Steps the router doesn't make: into a station and out of it by an
// entrance, and the escalators and elevators inside.

/** Step types made here; standard guidance words them by type. */
val STATION_STEP_TYPES = setOf("enterStation", "exitStation", "escalator", "elevator", "stairs")

/** A step this soon after the point still reaches it. */
private const val COVER_AFTER_METERS = 1.0

private data class Added(val s: Double, val segmentIndex: Int, val type: String, val station: StationVisit? = null)

private fun visits(line: WalkLine): List<Added> {
    val added = mutableListOf<Added>()
    for (segment in line.segments) {
        if (segment.mode != "walking") continue
        val entrances = line.edges.filter { it.segmentIndex == segment.index && it.entrance != null }
        val exit = if (line.segments.getOrNull(segment.index - 1)?.mode == "transit") entrances.firstOrNull() else null
        val enter = if (line.segments.getOrNull(segment.index + 1)?.mode == "transit") entrances.lastOrNull() else null
        fun visit(edge: NavEdge, isExit: Boolean) = StationVisit(edge.entrance!!.name ?: segment.entranceCorner, edge.entrance!!.ref, isExit)
        if (exit != null) added.add(Added(exit.startDistance, segment.index, "exitStation", visit(exit, true)))
        if (enter != null && enter !== exit) added.add(Added(enter.startDistance, segment.index, "enterStation", visit(enter, false)))
    }
    return added
}

/** Escalators, elevators and indoor stairs, which a walker goes straight onto without a turn. */
private fun climbs(line: WalkLine): List<Added> {
    val added = mutableListOf<Added>()
    line.edges.forEachIndexed { i, edge ->
        val via = viaOf(edge) ?: return@forEachIndexed
        val previous = line.edges.getOrNull(i - 1)
        if (line.segments.getOrNull(edge.segmentIndex)?.mode != "walking") return@forEachIndexed
        if (previous != null && viaOf(previous) == via && edge.startDistance - previous.endDistance <= 1) return@forEachIndexed
        val run = verticalAt(line, edge.startDistance - 1, edge.startDistance)
        if (run != null && (via != VerticalVia.Stairs || run.indoor)) added.add(Added(edge.startDistance, edge.segmentIndex, via.id))
    }
    return added
}

fun stationSteps(steps: List<NavStep>, line: WalkLine): List<NavStep> {
    val out = steps.toMutableList()
    for (add in visits(line) + climbs(line)) {
        val covering = out.indexOfFirst {
            it.segmentIndex == add.segmentIndex && it.startDistance >= add.s - CLIMB_LOOKAHEAD_METERS && it.startDistance <= add.s + COVER_AFTER_METERS
        }
        if (covering >= 0) {
            if (add.station != null) out[covering] = out[covering].copy(station = add.station)
            continue
        }
        out.add(
            NavStep(
                index = -1,
                segmentIndex = add.segmentIndex,
                startDistance = add.s,
                instruction = RouteInstruction(type = add.type, text = "", coordinate = line.at(add.s), distance = 0.0, duration = 0.0),
                station = add.station,
            ),
        )
    }
    return out
        .sortedWith(compareBy<NavStep> { it.startDistance }.thenBy { it.segmentIndex })
        .mapIndexed { index, step -> step.copy(index = index) }
}
