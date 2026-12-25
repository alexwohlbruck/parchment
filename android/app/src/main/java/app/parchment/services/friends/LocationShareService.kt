package app.parchment.services.friends

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.friends.RequestAnswer
import app.parchment.lib.time.isoString
import app.parchment.types.BroadcastResult
import app.parchment.types.BroadcastResults
import app.parchment.types.LocationSharingSettings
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
        api.send("DELETE", "location/e2ee/config/${URLEncoder.encode(friendHandle, Charsets.UTF_8.name()).replace("%40", "@")}", server = server)
    }

    suspend fun update(server: String, locations: List<OutgoingLocation>): List<BroadcastResult> {
        val body = api.send("POST", "location/e2ee/update", "{\"locations\":${json.encodeToString(locations)}}", server)
        return runCatching { json.decodeFromString<BroadcastResults>(body).results }.getOrDefault(emptyList())
    }

    /** Asks a friend's primary for a fresh fix. Over the per-viewer limit the server answers 429, read as `throttled`. */
    suspend fun request(server: String, friendHandle: String, reason: String): RequestAnswer = try {
        val body = buildJsonObject {
            put("friendHandle", friendHandle)
            put("reason", reason)
        }
        json.decodeFromString(api.send("POST", "location/e2ee/request", body.toString(), server))
    } catch (e: ApiException) {
        if (e.status != 429) throw e
        val now = isoString(System.currentTimeMillis())
        RequestAnswer("throttled", requestedAt = now, expiresAt = now)
    }

    suspend fun settings(server: String): LocationSharingSettings = api.get("location/e2ee/settings", server)

    suspend fun setNotifyOnLook(server: String, on: Boolean): LocationSharingSettings =
        json.decodeFromString(api.send("PUT", "location/e2ee/settings", "{\"notifyOnLook\":$on}", server))

    suspend fun friendLocations(server: String): List<EncryptedLocation> = api.get<EncryptedLocations>("location/e2ee/friends", server).locations

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
