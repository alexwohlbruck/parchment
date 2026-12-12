package app.parchment.lib.directions

import app.parchment.types.TripOption

/** The road the trip spends longest on in [mode], by distance, from its steps' street names. */
fun viaStreet(trip: TripOption, mode: String): String? {
    val meters = linkedMapOf<String, Double>()
    trip.segments.filter { canonicalMode(it.mode) == canonicalMode(mode) }.forEach { segment ->
        legDetail(segment).instructions.forEach { step ->
            val name = (step.streetName ?: step.streetRef)?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            meters[name] = (meters[name] ?: 0.0) + step.distance
        }
    }
    return meters.maxByOrNull { it.value }?.key
}
