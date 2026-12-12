package app.parchment.types

import java.time.Instant
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The client's trip shapes: web/src/types/directions.types.ts `TripsResponse` over server/src/types/unified-routing.types.ts
// `TripOption` and `TimelineSegment`. Each segment keeps the server's own object in [TimelineSegment.raw], so later phases read
// any field without changing the decoder.

/** The modes the planner takes (`SelectedMode`); `biking` is `cycling` everywhere client-side. */
object SelectedMode {
    const val MULTI = "multi"
    const val WALKING = "walking"
    const val DRIVING = "driving"
    const val BIKING = "biking"
    const val TRANSIT = "transit"

    /** Modes a user can select; anything else stored falls back to [MULTI]. */
    val SELECTABLE = listOf(MULTI, WALKING, DRIVING, BIKING, TRANSIT)
}

/** A stop: where it is, when known the place there, and any time the rider set on it. */
data class Waypoint(val point: Coordinates? = null, val place: Place? = null, val timeConstraint: WaypointTimeConstraint? = null)

enum class WaypointTimeMode(val id: String) { DepartAfter("departAfter"), ArriveBy("arriveBy") }

/** Leave after or arrive by [time] (ISO 8601, absent when only a stay is asked), and minutes to stay. */
data class WaypointTimeConstraint(val mode: WaypointTimeMode, val time: String? = null, val dwellTime: Int? = null)

data class CurrencyAmount(val amount: Double, val currency: String)

/** One leg part, flattened from the planner's segment with its transit details lifted to the top (`mapSegment`). */
data class TimelineSegment(
    val id: String,
    val legIndex: Int,
    val mode: String,
    val vehicleType: String,
    val startTime: Instant,
    val endTime: Instant,
    /** Seconds. */
    val duration: Double,
    /** Metres. */
    val distance: Double,
    val waitSeconds: Double? = null,
    val geometry: List<Coordinates> = emptyList(),
    val ownership: String = "personal",
    val sharedMobilityDetails: JsonObject? = null,
    val lineName: String? = null,
    val lineColor: String? = null,
    val lineTextColor: String? = null,
    /** Portolan's curated outline for the line, once [lineColor] is curated. */
    val lineShape: String? = null,
    val lineLongName: String? = null,
    val headsign: String? = null,
    val directionLabel: String? = null,
    val routeType: String? = null,
    val transitDetails: JsonObject? = null,
    /** The waypoint the segment ends at, with the stop's place on a leg's last segment. */
    val end: JsonObject? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    val sharedVehicleType: String? get() = (sharedMobilityDetails?.get("vehicleType") as? JsonPrimitive)?.content
}

data class TripOption(
    val id: String,
    val mode: String,
    val vehicleType: String,
    val totalDuration: Double,
    val totalDistance: Double,
    val segments: List<TimelineSegment>,
    val startTime: Instant,
    val endTime: Instant,
    val isRecommended: Boolean,
    val rank: Int,
    val cost: CurrencyAmount? = null,
    val co2Emissions: Double? = null,
    val departureProfile: JsonElement? = null,
    val vehicleInHand: JsonElement? = null,
)

/** A stop as the plan echoes it: [name] is what the timeline and markers label it. */
data class PlannedWaypoint(
    val id: String,
    val coordinate: Coordinates,
    val name: String,
    val place: Place? = null,
)

data class TripsResponse(
    val trips: List<TripOption>,
    val waypoints: List<PlannedWaypoint>,
    val earliestStart: Instant,
    val latestEnd: Instant,
    val metadata: JsonElement? = null,
)
