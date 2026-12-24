package app.parchment.services.guidance

import app.parchment.lib.api.ApiClient
import app.parchment.types.Coordinates
import app.parchment.types.StreetsPackage
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** `POST /offline/corridor` (14i): the driving graph around a route, for rerouting on the device after a wrong turn. */
class CorridorService(private val api: ApiClient) {
    suspend fun corridor(geometry: List<Coordinates>): StreetsPackage? {
        val body = buildJsonObject {
            putJsonArray("geometry") {
                for (point in geometry) add(buildJsonObject { put("lat", point.lat); put("lng", point.lng) })
            }
        }
        return api.post<StreetsPackage?>("/offline/corridor", body.toString())?.takeIf { it.profile == "driving" }
    }
}
