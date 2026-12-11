package app.parchment.services.guidance

import app.parchment.lib.api.ApiClient
import app.parchment.lib.directions.shifted
import app.parchment.lib.guidance.CandidateSet
import app.parchment.lib.guidance.VehicleCall
import app.parchment.lib.guidance.VehicleCandidate
import app.parchment.lib.guidance.stopKey
import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.lib.guidance.withRide
import app.parchment.services.transit.TransitDeparturesService
import app.parchment.stores.guidance.TransitScenario
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// Debug builds only, as the web's dev/guidance/miss-scenarios.ts and vehicle-scenarios.ts: each stages the guided leg and
// answers for the server so one transit state can be reached at will, for screenshots.

private const val MIN = 60_000.0

enum class TransitScenarioKind(val id: String) {
    /** The first ride left 3 minutes ago; the line's next run is 10 minutes out. */
    Missed("missed"),

    /** The first ride boards through a station whose entrance walk has steps. */
    Station("station"),

    /** Two runs leave about now, one skipping the stop to get off at, so riding asks which one this is; three more follow. */
    Vehicle("vehicle"),

    /** A plan arriving 5 minutes sooner is found 6 s in. */
    Itinerary("itinerary"),
}

class TransitScenarios(
    private val kind: TransitScenarioKind,
    api: ApiClient,
    departures: TransitDeparturesService,
    reroute: RerouteService,
) : TransitGuidanceService(api, departures, reroute), TransitScenario {
    override val service: TransitGuidanceService get() = this

    private var leg: List<TimelineSegment> = emptyList()

    override fun stage(segments: List<TimelineSegment>, nowMs: Double): List<TimelineSegment> {
        val ride = segments.indexOfFirst { it.mode == "transit" }
        if (ride < 0) return segments
        leg = when (kind) {
            TransitScenarioKind.Missed -> segments.mapIndexed { i, s -> if (i >= ride) s.shifted(nowMs - 3 * MIN - segments[ride].startTime.ms) else s }
            TransitScenarioKind.Station -> segments.mapIndexed { i, s -> if (i == ride) s.withEntrance() else s }
            else -> segments
        }
        return leg
    }

    override suspend fun nextRun(ride: TimelineSegment, minMs: Double): Double? =
        if (kind == TransitScenarioKind.Missed) maxOf(minMs, System.currentTimeMillis() + 10 * MIN) else super.nextRun(ride, minMs)

    override suspend fun transitItineraries(position: Coordinates, destination: Coordinates, departAt: Instant): List<TripOption> {
        val ride = leg.indexOfFirst { it.mode == "transit" }
        if (ride < 0) return super.transitItineraries(position, destination, departAt)
        val nowMs = departAt.toEpochMilli().toDouble()
        val rest = leg.drop(ride)
        return when (kind) {
            TransitScenarioKind.Missed -> listOf(plan(rest.map { it.shifted(nowMs + 10 * MIN - rest.first().startTime.ms) }, "later"))
            TransitScenarioKind.Itinerary -> listOf(plan(leg.map { it.shifted(-5 * MIN) }.mapIndexed { i, s -> if (i == ride) s.withRide(transitSegmentInput(s).copy(tripId = "sooner")) else s }, "sooner"))
            else -> super.transitItineraries(position, destination, departAt)
        }
    }

    override suspend fun boardingCandidates(ride: TimelineSegment, earliestMs: Double?, latestMs: Double?): CandidateSet? {
        if (kind != TransitScenarioKind.Vehicle) return super.boardingCandidates(ride, earliestMs, latestMs)
        val input = transitSegmentInput(ride)
        val start = input.startMs ?: return null
        val base = System.currentTimeMillis() - MIN
        val stops = input.intermediateStops + listOfNotNull(input.arrivalStop)
        val alight = input.arrivalStop?.let(::stopKey)
        fun run(id: String, delayMs: Double, skipAlight: Boolean = false) = VehicleCandidate(
            tripId = id,
            line = input.lineName.orEmpty(),
            color = input.lineColor,
            textColor = input.lineTextColor,
            routeType = input.routeType,
            headsign = input.headsign,
            departureMs = base + delayMs,
            calls = stops.filter { !skipAlight || stopKey(it) != alight }.map { VehicleCall(stopKey(it), (it.arrivalMs ?: start) - start + base + delayMs) },
        )
        return CandidateSet(
            candidates = listOf(run(input.tripId ?: "planned", 0.0), run("short", MIN, skipAlight = true)) + (1..3).map { run("later-$it", it * 8 * MIN) },
            known = stops.map(::stopKey),
        )
    }

    private fun plan(segments: List<TimelineSegment>, id: String) = TripOption(
        id = id,
        mode = "transit",
        vehicleType = "transit",
        totalDuration = (segments.last().endTime.ms - segments.first().startTime.ms) / 1000,
        totalDistance = segments.sumOf { it.distance },
        segments = segments,
        startTime = segments.first().startTime,
        endTime = segments.last().endTime,
        isRecommended = true,
        rank = 1,
    )
}

private val Instant.ms get() = toEpochMilli().toDouble()

/** The ride boarded through a station: an entrance walk with steps down to the platform. */
private fun TimelineSegment.withEntrance(): TimelineSegment {
    val start = geometry.firstOrNull() ?: return this
    val step = { type: String, instruction: String, seconds: Int, distance: Int, levelChange: Int? ->
        buildJsonObject {
            put("type", type)
            put("instruction", instruction)
            put("duration", seconds)
            put("distance", distance)
            levelChange?.let { put("levelChange", it) }
        }
    }
    val walk = buildJsonObject {
        put("estimate", false)
        put("seconds", 150)
        putJsonObject("geometry") {
            put("type", "LineString")
            putJsonArray("coordinates") {
                add(buildJsonArray { add(JsonPrimitive(start.lng - 0.0004)); add(JsonPrimitive(start.lat)) })
                add(buildJsonArray { add(JsonPrimitive(start.lng)); add(JsonPrimitive(start.lat)) })
            }
        }
        putJsonArray("steps") {
            add(step("enter", "Enter at the Trade St entrance", 15, 10, null))
            add(step("fare_gate", "Tap through the fare gates", 10, 5, null))
            add(step("escalator", "Take the escalator down to the platform", 40, 25, -1))
            add(step("platform", "Walk to the middle of the platform", 45, 40, null))
        }
    }
    val details = JsonObject((transitDetails ?: JsonObject(emptyMap())) + ("entrance" to buildJsonObject { put("walk", walk) }))
    return copy(transitDetails = details)
}
