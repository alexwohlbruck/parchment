package app.parchment.lib.car

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.directions.legDetail
import app.parchment.lib.i18n.Translate
import app.parchment.types.Coordinates
import app.parchment.types.TripOption

/** One driving route in the car's preview (14h-a): how it reads beside the others. */
data class CarRouteChoice(
    val trip: TripOption,
    /** "via {street}", from the longest named road. */
    val via: String?,
    /** "Fastest", or how much slower than the fastest. */
    val comparison: String,
)

/** Android Auto's route list and CarPlay's trip preview both stop at three. */
const val CAR_MAX_ROUTES = 3

/** The road the route spends longest on, by distance, from its driving steps' street names. */
fun carViaStreet(trip: TripOption): String? {
    val meters = linkedMapOf<String, Double>()
    trip.segments.filter { canonicalMode(it.mode) == "driving" }.forEach { segment ->
        legDetail(segment).instructions.forEach { step ->
            val name = (step.streetName ?: step.streetRef)?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            meters[name] = (meters[name] ?: 0.0) + step.distance
        }
    }
    return meters.maxByOrNull { it.value }?.key
}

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
            via = carViaStreet(trip)?.let { t("guidance.alternatives.via", mapOf("street" to it)) },
            comparison = if (index == 0 || slower < 60) t("guidance.car.preview.fastest")
            else t("guidance.alternatives.slower", mapOf("duration" to duration(slower))),
        )
    }
}
