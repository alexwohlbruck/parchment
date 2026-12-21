package app.parchment.wear.services.directions

import app.parchment.lib.api.ApiClient
import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.outdoors.RouteElevation
import app.parchment.lib.vehicles.Vehicles
import app.parchment.types.UserVehicles
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import app.parchment.types.Coordinates
import app.parchment.wear.lib.directions.rerouteInputs
import app.parchment.wear.lib.directions.RoutePlan
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.lib.directions.parseRoutePlans
import app.parchment.wear.services.location.Here
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The watch's own directions calls (31b), with its own session and a short timeout: the user is waiting with a raised wrist. */
class WatchDirectionsService(private val api: ApiClient, private val now: () -> Long = System::currentTimeMillis) {
    /** `POST /directions/estimates`: rough seconds in [mode], or null with no route. Premium only; a 403 reads as no time. */
    suspend fun estimate(from: Here, to: Here, mode: TravelMode): Double? {
        val body = buildJsonObject {
            putJsonArray("waypoints") {
                listOf(from, to).forEach { addJsonObject { put("lat", it.lat); put("lng", it.lng) } }
            }
            putJsonArray("modes") { add(mode.id) }
        }
        return api.decode<Estimates>(api.send("POST", "/directions/estimates", body.toString(), timeoutMs = TIMEOUT_MS)).estimates[mode.id]
    }

    /** `POST /directions/`: the first plan in one mode. */
    suspend fun plan(from: Here, to: Here, toName: String, mode: TravelMode): RoutePlan? = plans(from, to, toName, mode).firstOrNull()

    /** `POST /directions/`: up to three plans in one mode, the planner's best first (31o). */
    suspend fun plans(from: Here, to: Here, toName: String, mode: TravelMode): List<RoutePlan> {
        val body = buildJsonObject {
            putJsonArray("waypoints") {
                addJsonObject { putJsonObject("location") { put("lat", from.lat); put("lng", from.lng) }; put("type", "origin") }
                addJsonObject { putJsonObject("location") { put("lat", to.lat); put("lng", to.lng) }; put("type", "destination"); put("label", toName) }
            }
            put("selectedMode", mode.id)
            put("sortPreference", "earliest_arrival")
            putJsonObject("routingPreferences") {
                put("useKnownParkingLocations", true)
                put("useKnownVehicleLocations", true)
            }
            put("availableVehicles", JsonArray(if (mode == TravelMode.Walking) emptyList() else locatedVehicles()))
            if (RouteElevation.isShown(mode.id)) put("elevation", true)
        }
        return parseRoutePlans(api.decode<JsonObject>(api.send("POST", "/directions/", body.toString(), timeoutMs = PLAN_TIMEOUT_MS)), mode)
    }

    private var vehicles: Pair<Long, List<JsonObject>>? = null

    /** The user's active vehicles with a known spot, as the phone plans with them, so a trip can start with the walk to the car. */
    private suspend fun locatedVehicles(): List<JsonObject> {
        vehicles?.takeIf { now() - it.first < VEHICLES_FOR_MS }?.let { return it.second }
        val located = try {
            Vehicles.located(api.get<UserVehicles>("/vehicles", timeoutMs = TIMEOUT_MS).vehicles.filter { it.isActive })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return emptyList()
        }
        vehicles = now() to located
        return located
    }

    /** `POST /directions/reroute`: the rest of a segment from where the watch is, as the phone reroutes (31k). */
    suspend fun reroute(from: Coordinates, heading: Double?, speed: Double?, to: Coordinates, mode: String): List<NavSegmentInput>? {
        val body = buildJsonObject {
            putJsonObject("position") { put("lat", from.lat); put("lng", from.lng) }
            heading?.let { put("heading", it) }
            speed?.let { put("speed", it.coerceAtLeast(0.0)) }
            putJsonObject("destination") { put("lat", to.lat); put("lng", to.lng) }
            put("mode", canonicalMode(mode))
        }
        val segment = api.decode<JsonObject>(api.send("POST", "/directions/reroute", body.toString(), timeoutMs = TIMEOUT_MS))["segment"] as? JsonObject
        return segment?.let(::rerouteInputs)
    }

    @Serializable
    private data class Estimates(val estimates: Map<String, Double?> = emptyMap())

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val PLAN_TIMEOUT_MS = 20_000L
        const val VEHICLES_FOR_MS = 5 * 60_000L
    }
}
