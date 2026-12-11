package app.parchment.services.vehicles

import app.parchment.lib.api.ApiClient
import app.parchment.types.Coordinates
import app.parchment.types.OneVehicle
import app.parchment.types.UserVehicle
import app.parchment.types.UserVehicles
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A vehicle's editable fields; null clears a field. */
data class VehicleDraft(val type: String, val energyType: String?, val name: String?) {
    fun toJson() = buildJsonObject {
        put("type", type)
        put("energyType", energyType?.let(::JsonPrimitive) ?: JsonNull)
        put("name", name?.let(::JsonPrimitive) ?: JsonNull)
    }.toString()
}

/** The web's vehicles.service.ts: the six `/vehicles` routes, each needing only a session. */
class VehiclesService(private val api: ApiClient) {
    suspend fun list(server: String): List<UserVehicle> = api.get<UserVehicles>("vehicles/", server).vehicles

    suspend fun create(server: String, draft: VehicleDraft): UserVehicle = api.post<OneVehicle>("vehicles/", draft.toJson(), server).vehicle

    suspend fun update(server: String, id: String, draft: VehicleDraft): UserVehicle = api.patch<OneVehicle>("vehicles/$id", draft.toJson(), server).vehicle

    suspend fun delete(server: String, id: String) {
        api.send("DELETE", "vehicles/$id", server = server)
    }

    suspend fun activate(server: String, id: String) {
        api.send("POST", "vehicles/$id/activate", "{}", server)
    }

    /** The apps set locations by hand only, as the web does. */
    suspend fun setLocation(server: String, id: String, point: Coordinates): UserVehicle {
        val body = buildJsonObject {
            put("lat", point.lat)
            put("lng", point.lng)
            put("source", "manual")
        }
        return api.put<OneVehicle>("vehicles/$id/location", body.toString(), server).vehicle
    }
}
