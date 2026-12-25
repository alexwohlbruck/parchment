package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import kotlin.math.max
import kotlin.math.roundToInt

/** The web's test/fixtures/guidance/nav-routes.ts, for the voice and display tests. */
object VoiceFixtures {
    private val ORIGIN = Coordinates(35.2271, -80.8431)

    /** A polyline walked from ORIGIN as (bearing, metres) legs, one vertex per 10 m. */
    fun polyline(vararg legs: Pair<Double, Double>, origin: Coordinates = ORIGIN): List<Coordinates> {
        val points = mutableListOf(origin)
        var cursor = origin
        for ((bearing, metres) in legs) {
            val steps = max(1, (metres / 10).roundToInt())
            repeat(steps) {
                cursor = projectLatLng(cursor, metres / steps, bearing, 1.0)
                points += cursor
            }
        }
        return points
    }

    fun instruction(type: String, at: Coordinates, distance: Double = 0.0, modifier: String? = null, streetName: String? = null, text: String = "") =
        RouteInstruction(type = type, text = text, coordinate = at, distance = distance, modifier = modifier, streetName = streetName)

    /** 600 m north, right turn, 400 m east, left turn, 500 m north. */
    fun cityDrive(mode: String = "driving", startStreet: String? = null): NavSegmentInput {
        val geometry = polyline(0.0 to 600.0, 90.0 to 400.0, 0.0 to 500.0)
        return NavSegmentInput(
            mode = mode,
            geometry = geometry,
            instructions = listOf(
                instruction("start", geometry[0], 600.0, streetName = startStreet, text = "Head north"),
                instruction("turn", geometry[60], 400.0, modifier = "right", text = "Turn right"),
                instruction("turn", geometry[100], 500.0, modifier = "left", text = "Turn left"),
                instruction("destination", geometry[150], text = "Arrive"),
            ),
            edgeSegments = listOf(RouteEdgeSegment(startDistance = 0.0, endDistance = 1500.0, speedLimit = 50.0)),
        )
    }

    /** North 1000 m up Rogers Avenue on foot, then right onto Bedford Avenue. */
    fun gridWalk(): NavRoute {
        val line = polyline(0.0 to 1000.0, 90.0 to 200.0)
        return buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = line,
                    instructions = listOf(
                        instruction("start", line[0], 1000.0, streetName = "Rogers Avenue"),
                        instruction("turn", line[100], 200.0, modifier = "right", streetName = "Bedford Avenue"),
                        instruction("destination", line.last()),
                    ),
                ),
            ),
        )
    }

    /** The route with one step moved, as the web's tests do by assignment. */
    fun NavRoute.withStep(index: Int, transform: (NavStep) -> NavStep) = NavRoute(
        points, cumulative, length, segments, steps.mapIndexed { i, step -> if (i == index) transform(step) else step },
        edges, hazards, drivingSide, laneLine,
    )

    fun puckAt(route: NavRoute, s: Double, speed: Double) = PuckState(
        position = pointAt(route, s), bearing = smoothedBearingAt(route, s, 5.0), s = s, speed = speed,
        snapped = true, stepIndex = stepIndexAt(route, s), estimated = false,
    )
}
