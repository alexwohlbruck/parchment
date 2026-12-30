package app.parchment.services.devices

import app.parchment.lib.api.ApiClient
import app.parchment.lib.devices.DeviceWire
import app.parchment.lib.friends.RequestAnswer
import java.net.URLEncoder
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The web's devices.service.ts plus the device-side calls the web never makes: registering, reporting and push tokens. */
class DevicesService(private val api: ApiClient) {
    @Serializable
    data class Registration(
        val deviceId: String,
        val platform: String = "android",
        val formFactor: String,
        val appVersion: String?,
        val osVersion: String?,
        val encryptedInfo: String? = null,
    )

    @Serializable
    data class Registered(val device: DeviceWire, val primaryDeviceId: String? = null)

    @Serializable
    data class Push(val ios: Boolean = false, val android: Boolean = false)

    @Serializable
    data class Listing(val devices: List<DeviceWire> = emptyList(), val primaryDeviceId: String? = null, val push: Push = Push())

    @Serializable
    data class PushToken(val kind: String, val token: String, val capabilities: List<String>)

    /** `GET /location/e2ee/requests/:id`. */
    @Serializable
    data class ResolvedRequest(val kind: String, val viewers: List<String> = emptyList(), val look: Boolean = false)

    @Serializable
    private data class Report(val encryptedLocation: String, val nonce: String)

    suspend fun register(server: String, registration: Registration): Registered =
        json.decodeFromString(api.send("POST", "devices", json.encodeToString(registration), server))

    suspend fun list(server: String): Listing = json.decodeFromString(api.send("GET", "devices", server = server))

    suspend fun makePrimary(server: String) {
        api.send("POST", "devices/current/primary", server = server)
    }

    suspend fun removeCurrent(server: String) {
        api.send("DELETE", "devices/current", server = server)
    }

    suspend fun remove(server: String, id: String) {
        api.send("DELETE", "devices/${encode(id)}", server = server)
    }

    suspend fun report(server: String, encryptedLocation: String, nonce: String) {
        api.send("POST", "devices/current/location", json.encodeToString(Report(encryptedLocation, nonce)), server)
    }

    suspend fun locate(server: String, id: String): RequestAnswer =
        json.decodeFromString(api.send("POST", "devices/${encode(id)}/locate", server = server))

    suspend fun setPushToken(server: String, token: PushToken) {
        api.send("PUT", "devices/current/push-tokens", json.encodeToString(token), server)
    }

    suspend fun removePushToken(server: String, kind: String) {
        api.send("DELETE", "devices/current/push-tokens/$kind", server = server)
    }

    suspend fun resolveRequest(server: String, id: String): ResolvedRequest =
        json.decodeFromString(api.send("GET", "location/e2ee/requests/${encode(id)}", server = server))

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())

    private companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
