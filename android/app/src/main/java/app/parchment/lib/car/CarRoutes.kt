package app.parchment.lib.car

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.directions.viaStreet
import app.parchment.lib.i18n.Translate
import app.parchment.types.Coordinates
import app.parchment.types.TripOption
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One driving route in the car's preview (14h-a): how it reads beside the others. */
data class CarRouteChoice(
    val trip: TripOption,
    /** "via {street}", from the longest named road. */
    val via: String?,
    /** "Fastest", or how much slower than the fastest; none when it's the only route. */
    val comparison: String?,
)

/** Android Auto's route list and CarPlay's trip preview both stop at three. */
const val CAR_MAX_ROUTES = 3

/** A drive, perhaps with a walk to or from the car; transit and cycling stay on the phone. */
fun isCarDrive(trip: TripOption): Boolean {
    val modes = trip.segments.map { canonicalMode(it.mode) }
    return "driving" in modes && modes.all { it == "driving" || it == "walking" }
}

fun carRouteLine(trip: TripOption): List<Coordinates> = trip.segments.flatMap { it.geometry }

/** Up to three driving trips, fastest first, each labelled against the fastest. */
fun carRouteChoices(trips: List<TripOption>, t: Translate, duration: (Double) -> String): List<CarRouteChoice> {
    val driving = trips.filter(::isCarDrive)
        .sortedBy { it.totalDuration }
        .take(CAR_MAX_ROUTES)
    val fastest = driving.firstOrNull()?.totalDuration ?: return emptyList()
    return driving.mapIndexed { index, trip ->
        val slower = trip.totalDuration - fastest
        CarRouteChoice(
            trip = trip,
            via = viaStreet(trip, "driving")?.let { t("guidance.alternatives.via", mapOf("street" to it)) },
            comparison = if (driving.size == 1) null
            else if (index == 0 || slower < 60) t("guidance.car.preview.fastest")
            else t("guidance.alternatives.slower", mapOf("duration" to duration(slower))),
        )
    }
}

/** Names the trip's destination after the place the driver chose, whatever the planner called that point. */
fun carDestinationNamed(trip: TripOption, title: String): TripOption {
    val last = trip.segments.lastOrNull() ?: return trip
    val end = JsonObject((last.end ?: JsonObject(emptyMap())) + ("label" to JsonPrimitive(title)))
    return trip.copy(segments = trip.segments.dropLast(1) + last.copy(end = end))
}
