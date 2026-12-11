package app.parchment.services.auth

import app.parchment.lib.api.ApiClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The watch waiting on a sign-in code (`GET /auth/device-codes/:userCode`). */
@Serializable
data class DeviceCodeRequest(val platform: Platform, val model: String) {
    @Serializable
    enum class Platform(val nameKey: String) {
        @SerialName("watchos") WatchOs("watch.sessions.appleWatch"),
        @SerialName("wearos") WearOs("watch.sessions.wearOs"),
    }
}

/** `device-code.service.ts`: a signed-in phone approving or declining a watch's sign-in code. */
open class DeviceCodeService(private val api: ApiClient) {
    open suspend fun describe(userCode: String): DeviceCodeRequest = api.get(path(userCode))

    open suspend fun approve(userCode: String) {
        api.send("POST", "${path(userCode)}/approve")
    }

    open suspend fun deny(userCode: String) {
        api.send("POST", "${path(userCode)}/deny")
    }

    private fun path(userCode: String) = "auth/device-codes/$userCode"
}
