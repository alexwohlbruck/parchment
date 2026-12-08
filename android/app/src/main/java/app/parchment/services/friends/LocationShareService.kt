package app.parchment.services.friends

import app.parchment.lib.api.ApiClient
import app.parchment.types.EncryptedLocation
import app.parchment.types.EncryptedLocations
import app.parchment.types.OutgoingLocation
import app.parchment.types.ShareConfig
import app.parchment.types.ShareConfigs
import java.net.URLEncoder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The web's location-share.service.ts: share configs and encrypted locations, both ways. Every call needs `location:sharing`. */
class LocationShareService(private val api: ApiClient) {
    suspend fun configs(server: String): List<ShareConfig> = api.get<ShareConfigs>("location/e2ee/config", server).configs

    /** [expiresAt] ISO, or null for until turned off. */
    suspend fun share(server: String, friendHandle: String, expiresAt: String?) {
        val body = buildJsonObject {
            put("friendHandle", friendHandle)
            put("enabled", true)
            put("expiresAt", expiresAt?.let(::JsonPrimitive) ?: JsonNull)
        }
        api.send("POST", "location/e2ee/config", body.toString(), server)
    }

    suspend fun stop(server: String, friendHandle: String) {
        api.send("DELETE", "location/e2ee/config/${URLEncoder.encode(friendHandle, Charsets.UTF_8).replace("%40", "@")}", server = server)
    }

    suspend fun update(server: String, locations: List<OutgoingLocation>) {
        api.send("POST", "location/e2ee/update", "{\"locations\":${json.encodeToString(locations)}}", server)
    }

    suspend fun friendLocations(server: String): List<EncryptedLocation> = api.get<EncryptedLocations>("location/e2ee/friends", server).locations

    private companion object {
        val json = Json
    }
}
