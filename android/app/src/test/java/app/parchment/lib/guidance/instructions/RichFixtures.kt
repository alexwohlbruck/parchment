package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteHazard
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.buildNavRoute

/** The web's rich-instruction test routes. */
object RichFixtures {
    /** 600 m north on Tryon, right onto Trade, 400 m east, left onto College, 500 m north. */
    val geometry = polyline(0.0 to 600.0, 90.0 to 400.0, 0.0 to 500.0)

    fun edge(start: Double, end: Double, build: RouteEdgeSegment.() -> RouteEdgeSegment = { this }) = RouteEdgeSegment(start, end).build()

    fun hazard(kind: String, s: Double, end: Double? = null) = RouteHazard(kind, "low", s, end, geometry[0])

    fun city(
        hazards: List<Pair<String, Double>> = emptyList(),
        edges: List<RouteEdgeSegment> = emptyList(),
        right: RouteInstruction.() -> RouteInstruction = { this },
        left: RouteInstruction.() -> RouteInstruction = { this },
        mode: String = "driving",
    ): NavRoute = buildNavRoute(
        listOf(
            NavSegmentInput(
                mode = mode,
                geometry = geometry,
                instructions = listOf(
                    instruction("start", geometry[0], 600.0, 60.0, streetName = "Tryon Street"),
                    instruction("turn", geometry[60], 400.0, 40.0, modifier = "right", streetName = "Trade Street").right(),
                    instruction("turn", geometry[100], 500.0, 50.0, modifier = "left", streetName = "College Street").left(),
                    instruction("destination", geometry[150]),
                ),
                hazards = hazards.map { (kind, s) -> hazard(kind, s) },
                edgeSegments = edges,
            ),
        ),
    )

    fun plan(vararg lanes: Pair<List<String>, Boolean>) = LanePlan(lanes.map { (arrows, valid) -> Lane(arrows, valid, recommended = false) })
}
