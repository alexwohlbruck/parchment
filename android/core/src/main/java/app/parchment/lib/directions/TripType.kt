package app.parchment.lib.directions

import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption

// The web's lib/directions/trip-type.ts: a trip's type is the combination of modes, not the longest one.

data class TripTypeSegment(
    val mode: String,
    val duration: Double = 0.0,
    val waitSeconds: Double? = null,
    val routeType: String? = null,
    /** The shared vehicle's type when the segment is a shared ride; [shared] marks one without a type. */
    val sharedVehicleType: String? = null,
    val shared: Boolean = sharedVehicleType != null,
)

/** [key] is under `directions.tripTypes`; the icon comes from [iconMode]. */
data class TripType(val key: String, val iconMode: String)

/** Walking below this in motion is access or transfer, not a journey of its own. */
private const val SIGNIFICANT_WALK_SEC = 900

fun tripType(segments: List<TripTypeSegment>): TripType {
    fun has(mode: String) = segments.any { it.mode == mode }
    val sharedSegment = segments.firstOrNull { it.shared }
    val scooter = sharedSegment?.sharedVehicleType == "scooter"

    if (!has("transit")) {
        if (sharedSegment != null) return TripType(if (scooter) "scootershare" else "bikeshare", "cycling")
        if (has("rideshare")) return TripType("rideshare", "rideshare")
        if (has("driving")) return TripType("driving", "driving")
        if (has("cycling")) return TripType("cycling", "cycling")
        return TripType("walking", "walking")
    }
    if (has("driving")) return TripType("parkAndRide", "transit")
    if (has("rideshare")) return TripType("transitRideshare", "transit")
    if (sharedSegment != null) return TripType(if (scooter) "transitScooter" else "transitBikeShare", "transit")
    if (has("cycling")) return TripType("transitBike", "transit")
    val walkSec = segments.filter { it.mode == "walking" }.sumOf { movingDuration(it.duration, it.waitSeconds) }
    return TripType(if (walkSec >= SIGNIFICANT_WALK_SEC) "transitWalking" else "transit", "transit")
}

/** The ride the trip's icon represents: its longest transit segment. */
fun longestTransitSegment(segments: List<TripTypeSegment>): TripTypeSegment? =
    segments.filter { it.mode == "transit" }.maxByOrNull { it.duration }

/** Most common ways of getting around first, combined trips after. */
val TRIP_TYPE_ORDER = listOf(
    "transit", "transitWalking", "driving", "walking", "cycling", "bikeshare", "scootershare", "rideshare",
    "transitBikeShare", "transitScooter", "parkAndRide", "transitBike", "transitRideshare",
)

data class TripGroup<T>(val key: String, val trips: List<T>)

/** Trips by type, common types first, each group in rank order (`trip-groups.ts`). */
fun <T> groupByTripType(trips: List<T>, rank: (T) -> Int, segments: (T) -> List<TripTypeSegment>): List<TripGroup<T>> {
    val groups = LinkedHashMap<String, MutableList<T>>()
    byRank(trips, rank).forEach { trip -> groups.getOrPut(tripType(segments(trip)).key) { mutableListOf() }.add(trip) }
    fun order(key: String) = TRIP_TYPE_ORDER.indexOf(key).let { if (it == -1) TRIP_TYPE_ORDER.size else it }
    return groups.map { (key, members) -> TripGroup(key, members) }.sortedBy { order(it.key) }
}

val TimelineSegment.isShared get() = sharedMobilityDetails != null

fun TimelineSegment.typeSegment() = TripTypeSegment(mode, duration, waitSeconds, routeType, sharedVehicleType, isShared)

fun TripOption.typeSegments() = segments.map { it.typeSegment() }
