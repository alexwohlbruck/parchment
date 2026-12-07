package app.parchment.lib.directions

import app.parchment.lib.search.getSearchResultName
import app.parchment.types.Waypoint
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// The web's lib/directions/trip-request.ts: the `POST /directions/` body and the key that stops a search being planned twice.

/** A number as JavaScript prints it: whole numbers without a decimal point. */
internal fun jsNumber(value: Double): String = if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()

fun tripRequestKey(
    waypoints: List<Waypoint>,
    mode: String,
    sort: String,
    excludedModes: List<String>,
    departureTime: String?,
    preferences: JsonObject,
): String {
    val coords = waypoints.mapNotNull { it.point }.joinToString(";") { "${jsNumber(it.lat)},${jsNumber(it.lng)}" }
    return "$coords|$mode|$sort|${excludedModes.joinToString(",")}|${departureTime.orEmpty()}|$preferences"
}

data class TripRequestInputs(
    val selectedMode: String,
    val sort: String,
    val excludedModes: List<String>,
    val routingPreferences: JsonObject,
    val departureTime: String?,
    /** The trip's arrive-by time, set on the destination. */
    val arriveBy: String? = null,
    /** Heading and speed at the origin, sent when the trip starts from the current location. */
    val originMotion: StartMotion? = null,
    val requestId: String,
    /** The rider's located vehicles (`locatedVehicles`), or none when known vehicle locations are off. */
    val availableVehicles: List<JsonObject> = emptyList(),
    /** Left out on a trip's first leg; on later legs what the rider still holds, or JsonNull. */
    val heldVehicle: JsonElement? = null,
)

/** The address line the router snaps onto, so a building is reached from its own street. */
private fun waypointAddress(waypoint: Waypoint): String? =
    waypoint.place?.address?.value?.let { it.street1?.ifEmpty { null } ?: it.formatted?.ifEmpty { null } }

fun tripRequest(waypoints: List<Waypoint>, inputs: TripRequestInputs): JsonObject = buildJsonObject {
    putJsonArray("waypoints") {
        waypoints.forEachIndexed { i, wp ->
            val point = wp.point ?: return@forEachIndexed
            add(buildJsonObject {
                putJsonObject("location") {
                    put("lat", point.lat)
                    put("lng", point.lng)
                }
                put("type", if (i == 0) "origin" else if (i == waypoints.lastIndex) "destination" else "via")
                put("label", wp.place?.let(::getSearchResultName).orEmpty())
                waypointAddress(wp)?.let { put("address", it) }
                val timed = constraintRequestFields(wp.timeConstraint)
                timed.departAfter?.let { put("departAfter", it) }
                (timed.arriveBy ?: inputs.arriveBy?.takeIf { i == waypoints.lastIndex && i > 0 })?.let { put("arriveBy", it) }
                timed.dwellTime?.let { put("dwellTime", it) }
                if (i == 0 && wp.isCurrentLocation) inputs.originMotion?.let { motion ->
                    motion.heading?.let { put("heading", it) }
                    motion.speed?.let { put("speed", it) }
                }
            })
        }
    }
    put("selectedMode", inputs.selectedMode)
    if (inputs.sort != DEFAULT_TRIP_SORT) put("sortPreference", inputs.sort)
    put("excludedModes", JsonArray(inputs.excludedModes.map(::JsonPrimitive)))
    put("availableVehicles", JsonArray(inputs.availableVehicles))
    put("routingPreferences", inputs.routingPreferences)
    inputs.departureTime?.let { put("preferredDepartureTime", it) }
    inputs.heldVehicle?.let { put("heldVehicle", it) }
    put("requestId", inputs.requestId)
}

/** `frontend-<ms>-<random>`, as the web names its requests. */
fun tripRequestId(now: Long = System.currentTimeMillis()): String {
    val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
    return "frontend-$now-" + (1..9).map { chars.random() }.joinToString("")
}

const val DEFAULT_TRIP_SORT = "balanced"

/** The sorts a rider can pick, `balanced` (the server's own order) first. */
val TRIP_SORTS = listOf(DEFAULT_TRIP_SORT, "shortest", "earliest_arrival", "cheapest", "fewest_transfers", "least_walking", "greenest")
