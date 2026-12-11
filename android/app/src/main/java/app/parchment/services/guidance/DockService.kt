package app.parchment.services.guidance

import app.parchment.lib.api.ApiClient
import app.parchment.lib.guidance.DockAlternative
import app.parchment.lib.guidance.DockNeed
import app.parchment.types.Coordinates
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The web's services/guidance/dock-watch.service.ts.

data class StationStatus(val stationId: String, val name: String, val bikes: Int, val docks: Int) {
    fun available(need: DockNeed): Int = if (need == DockNeed.Dock) docks else bikes
}

/** Where the dock watch reads stations from: the server, or a debug scenario over it. */
interface DockSource {
    /** `GET /gbfs/station`: the station at [location], or null when there's none. */
    suspend fun station(location: Coordinates): StationStatus?

    /** `GET /gbfs/station/alternatives`: other stations with what's needed, toward [target] when given. */
    suspend fun alternatives(location: Coordinates, need: DockNeed, target: Coordinates?): List<DockAlternative>

    /** Milliseconds until the next check, given what the watch would wait. */
    fun pollInterval(defaultMs: Long): Long = defaultMs
}

private const val STATION_RADIUS_METERS = 60

class DockService(private val api: ApiClient) : DockSource {
    override suspend fun station(location: Coordinates): StationStatus? =
        stationStatus(api.get<JsonObject?>("/gbfs/station?lat=${location.lat}&lng=${location.lng}&radius=$STATION_RADIUS_METERS"))

    override suspend fun alternatives(location: Coordinates, need: DockNeed, target: Coordinates?): List<DockAlternative> {
        val toward = target?.let { "&toLat=${it.lat}&toLng=${it.lng}" }.orEmpty()
        return dockAlternatives(api.get<JsonObject?>("/gbfs/station/alternatives?lat=${location.lat}&lng=${location.lng}&need=${need.id}$toward"))
    }
}

internal fun stationStatus(json: JsonObject?): StationStatus? {
    val id = json?.str("stationId") ?: return null
    return StationStatus(
        stationId = id,
        name = json.str("name").orEmpty(),
        bikes = (json.num("numBikesAvailable") ?: 0.0).toInt() + (json.num("numEbikesAvailable") ?: 0.0).toInt(),
        docks = (json.num("numDocksAvailable") ?: 0.0).toInt(),
    )
}

internal fun dockAlternatives(json: JsonObject?): List<DockAlternative> =
    (json?.get("alternatives") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { a ->
        val location = a["location"] as? JsonObject
        DockAlternative(
            stationId = a.str("stationId") ?: return@mapNotNull null,
            name = a.str("name").orEmpty(),
            location = Coordinates(location?.num("lat") ?: return@mapNotNull null, location.num("lng") ?: return@mapNotNull null),
            available = (a.num("available") ?: 0.0).toInt(),
            fromOriginal = a.num("fromOriginal") ?: 0.0,
            toTarget = a.num("toTarget"),
        )
    }

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
