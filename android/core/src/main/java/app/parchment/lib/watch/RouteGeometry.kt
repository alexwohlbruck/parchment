package app.parchment.lib.watch

import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.directions.timelineSegments
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToLong

/** `/parchment/route`'s whole message stays under this, steps and line included (31k). */
const val ROUTE_MESSAGE_MAX_BYTES = 30_000

private const val MIN_SEGMENT_POINTS = 2

/** The guided leg as the watch can guide on it alone, its lines thinned until [message] fits [maxBytes]. */
fun routeGeometry(
    inputs: List<NavSegmentInput>,
    message: (List<WatchGuideSegment>) -> ByteArray,
    maxBytes: Int = ROUTE_MESSAGE_MAX_BYTES,
    segments: List<TimelineSegment> = emptyList(),
): List<WatchGuideSegment> {
    val plans = if (segments.size == inputs.size) segments.map(::planSegment) else emptyList()
    var share = 1.0
    while (true) {
        val geometry = inputs.mapIndexed { i, input -> guideSegment(input, share).copy(plan = plans.getOrNull(i)) }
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

private val PLAN_KEYS = setOf("mode", "startTime", "endTime", "duration", "distance", "waitSeconds", "ownership", "legIndex", "end", "details")

/** What a segment's stages and handoffs read, without the line and steps [WatchGuideSegment] already carries. */
fun planSegment(segment: TimelineSegment): JsonObject = buildJsonObject {
    put("mode", segment.mode)
    put("startTime", segment.startTime.toString())
    put("endTime", segment.endTime.toString())
    put("duration", segment.duration)
    put("distance", segment.distance)
    segment.waitSeconds?.let { put("waitSeconds", it) }
    put("ownership", segment.ownership)
    put("legIndex", segment.legIndex)
    segment.end?.let { put("end", JsonObject(it - "place")) }
    val line = listOfNotNull(
        segment.lineName?.let { "shortName" to JsonPrimitive(it) },
        segment.lineColor?.let { "color" to JsonPrimitive(it) },
        segment.lineTextColor?.let { "textColor" to JsonPrimitive(it) },
        segment.headsign?.let { "headsign" to JsonPrimitive(it) },
    )
    val ride = segment.transitDetails?.let { JsonObject(it + line) }
    val details = listOfNotNull(ride?.let { "transitDetails" to it }, segment.sharedMobilityDetails?.let { "sharedMobilityDetails" to it })
    if (details.isNotEmpty()) put("details", JsonObject(details.toMap()))
}

/** The plan's segments a route carries, each on its own line, or none when any is missing. */
fun planSegments(geometry: List<WatchGuideSegment>): List<TimelineSegment> =
    planSegments(geometry.map { it.plan }, geometry.map { segment -> segment.points.mapNotNull(::coordinates) })

/** Segments kept by [planSegment], each given back its [lines] entry; none when any is missing. */
fun planSegments(plans: List<JsonObject?>, lines: List<List<Coordinates>>): List<TimelineSegment> {
    if (plans.isEmpty() || plans.size != lines.size || plans.any { it == null }) return emptyList()
    return timelineSegments(plans.mapIndexed { i, plan ->
        val line = JsonArray(lines[i].map { buildJsonObject { put("lat", it.lat); put("lng", it.lng) } })
        JsonObject(plan!!.filterKeys { it in PLAN_KEYS } + ("geometry" to line))
    })
}

private fun coordinates(point: List<Double>): Coordinates? = if (point.size >= 2) Coordinates(point[1], point[0]) else null

/** Six decimals, about 10 cm: more is noise on the wire. */
private fun round(degrees: Double): Double = (degrees * 1e6).roundToLong() / 1e6
