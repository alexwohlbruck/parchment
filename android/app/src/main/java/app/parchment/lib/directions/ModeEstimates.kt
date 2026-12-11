package app.parchment.lib.directions

import app.parchment.types.Coordinates
import app.parchment.types.SelectedMode
import java.util.Locale

// The web's lib/directions/mode-estimates.ts: each mode's travel time, planned beating estimated.

/** The modes the estimates call takes (`ESTIMATE_MODES`). */
val ESTIMATE_MODES = listOf(SelectedMode.WALKING, SelectedMode.BIKING, SelectedMode.DRIVING, SelectedMode.TRANSIT)

/** Seconds per mode; a present key with a null value means the mode has no route. */
typealias TravelTimes = Map<String, Double?>

sealed interface TravelTime {
    data class Ready(val seconds: Double) : TravelTime
    data object None : TravelTime
    data object Loading : TravelTime
    data object Unknown : TravelTime
}

/** Coordinates to about 10 m, so a wandering fix still hits the cache. */
fun travelTimesKey(points: List<Coordinates>, departureTime: String?, preferences: String): String {
    val coords = points.joinToString(";") { String.format(Locale.ROOT, "%.4f,%.4f", it.lat, it.lng) }
    return "$coords|${departureTime.orEmpty()}|$preferences"
}

/** The trip a list leads with: its recommended one, else its first. */
fun <T> leadTrip(trips: List<T>, isRecommended: (T) -> Boolean): T? = trips.firstOrNull(isRecommended) ?: trips.firstOrNull()

fun travelTimeFor(mode: String, planned: TravelTimes?, estimated: TravelTimes?, loading: Boolean): TravelTime {
    val known = planned != null && mode in planned
    val present = known || (estimated != null && mode in estimated)
    val seconds = if (known) planned!![mode] else estimated?.get(mode)
    return when {
        present && seconds == null -> TravelTime.None
        seconds != null -> TravelTime.Ready(seconds)
        loading -> TravelTime.Loading
        else -> TravelTime.Unknown
    }
}

/** The quickest mode once every mode has a time, standing in for a mixed trip nobody has planned yet. */
fun fastestTravelTime(planned: TravelTimes?, estimated: TravelTimes?, loading: Boolean): TravelTime {
    val known = estimated.orEmpty() + planned.orEmpty()
    if (!ESTIMATE_MODES.all { it in known }) return if (loading) TravelTime.Loading else TravelTime.Unknown
    val seconds = ESTIMATE_MODES.mapNotNull { known[it] }
    return seconds.minOrNull()?.let { TravelTime.Ready(it) } ?: TravelTime.None
}

/** Modes still without a time, leaving out the one a full plan is answering. */
fun modesToEstimate(planning: String, planned: TravelTimes?, estimated: TravelTimes?): List<String> =
    ESTIMATE_MODES.filter { it != planning && !(planned != null && it in planned) && !(estimated != null && it in estimated) }

const val TRAVEL_TIMES_KEPT = 30

/** Merges [times] into the entry at [key], dropping the least recently written past [max]. */
fun withTravelTimes(map: Map<String, TravelTimes>, key: String, times: TravelTimes, max: Int = TRAVEL_TIMES_KEPT): Map<String, TravelTimes> {
    val next = LinkedHashMap(map)
    val merged = next.remove(key).orEmpty() + times
    next[key] = merged
    while (next.size > max) next.remove(next.keys.first())
    return next
}
