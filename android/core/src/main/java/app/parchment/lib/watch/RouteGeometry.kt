package app.parchment.lib.watch

import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.types.Coordinates
import kotlin.math.roundToLong

/** `/parchment/route`'s whole message stays under this, steps and line included (31k). */
const val ROUTE_MESSAGE_MAX_BYTES = 30_000

private const val MIN_SEGMENT_POINTS = 2

/** The guided leg as the watch can guide on it alone, its lines thinned until [message] fits [maxBytes]. */
fun routeGeometry(
    inputs: List<NavSegmentInput>,
    message: (List<WatchGuideSegment>) -> ByteArray,
    maxBytes: Int = ROUTE_MESSAGE_MAX_BYTES,
): List<WatchGuideSegment> {
    var share = 1.0
    while (true) {
        val geometry = inputs.map { guideSegment(it, share) }
        if (message(geometry).size <= maxBytes || geometry.all { it.points.size <= MIN_SEGMENT_POINTS }) return geometry
        share /= 2
    }
}

private fun guideSegment(input: NavSegmentInput, share: Double): WatchGuideSegment {
    val points = input.geometry.map { listOf(round(it.lng), round(it.lat)) }
    val max = maxOf(MIN_SEGMENT_POINTS, (points.size * share).toInt())
    return WatchGuideSegment(
        mode = input.mode,
        points = thinLine(points, max),
        instructions = input.instructions.map { i ->
            WatchInstruction(
                type = i.type,
                modifier = i.modifier,
                text = i.text,
                at = i.coordinate?.let { listOf(round(it.lng), round(it.lat)) },
                distance = i.distance,
                duration = i.duration,
                street = i.streetName,
                exit = i.exitNumber,
            )
        },
        duration = input.duration,
    )
}

/** What the engine builds its route from, out of a route the other device sent. */
fun navInputs(geometry: List<WatchGuideSegment>): List<NavSegmentInput> = geometry.map { segment ->
    NavSegmentInput(
        mode = segment.mode,
        geometry = segment.points.mapNotNull(::coordinates),
        duration = segment.duration,
        instructions = segment.instructions.map { i ->
            RouteInstruction(
                type = i.type,
                text = i.text,
                coordinate = i.at?.let(::coordinates),
                distance = i.distance,
                streetName = i.street,
                modifier = i.modifier,
                exitNumber = i.exit,
                duration = i.duration,
            )
        },
    )
}

private fun coordinates(point: List<Double>): Coordinates? = if (point.size >= 2) Coordinates(point[1], point[0]) else null

/** Six decimals, about 10 cm: more is noise on the wire. */
private fun round(degrees: Double): Double = (degrees * 1e6).roundToLong() / 1e6
