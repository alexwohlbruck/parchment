package app.parchment.wear.services.auth

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** `POST /auth/device-codes`: what the watch shows, and the secret it polls with. */
@Serializable
data class DeviceCode(val deviceCode: String, val userCode: String, val verificationUri: String, val interval: Int, val expiresIn: Int)

@Serializable
data class SessionGrant(val token: String, val expiresAt: String, val sessionId: String)

/** One poll's answer, by the error `code` the server sends with each status. */
sealed interface PollResult {
    data object Pending : PollResult
    data object SlowDown : PollResult
    data object Expired : PollResult
    data object Denied : PollResult
    data object Unreachable : PollResult
    data class Approved(val grant: SessionGrant) : PollResult
}

sealed interface DeviceCodeOutcome {
    data class Approved(val grant: SessionGrant) : DeviceCodeOutcome
    data object Expired : DeviceCodeOutcome
    data object Denied : DeviceCodeOutcome
}

/** The watch's half of RFC 8628 sign-in (31a *Device codes*), against [server] with no session. */
class DeviceCodeService(private val api: ApiClient, private val server: () -> String) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun request(deviceId: String, model: String): DeviceCode {
        val body = buildJsonObject {
            put("platform", "wearos")
            put("model", model.take(MODEL_MAX).ifBlank { "Wear OS" })
            put("deviceId", deviceId)
        }
        return json.decodeFromString(DeviceCode.serializer(), api.send("POST", "/auth/device-codes", body.toString(), server = server()))
    }

    suspend fun poll(deviceCode: String): PollResult {
        val body = buildJsonObject { put("deviceCode", deviceCode) }.toString()
        return try {
            PollResult.Approved(json.decodeFromString(SessionGrant.serializer(), api.send("POST", "/auth/device-codes/token", body, server = server())))
        } catch (e: ApiException) {
            pollError(e.status, e.body)
        } catch (_: IOException) {
            PollResult.Unreachable
        }
    }

    private fun pollError(status: Int, body: String?): PollResult {
        val code = body?.let { runCatching { json.parseToJsonElement(it).jsonObject["code"]?.jsonPrimitive?.content }.getOrNull() }
        return when (code ?: status.toString()) {
            "authorization_pending", "428" -> PollResult.Pending
            "slow_down", "429" -> PollResult.SlowDown
            "expired", "410" -> PollResult.Expired
            "denied", "403" -> PollResult.Denied
            else -> PollResult.Unreachable
        }
    }

    private companion object {
        const val MODEL_MAX = 64
    }
}

/**
 * Polls every [DeviceCode.interval] seconds until the code is approved, denied or expired, adding 5 s for the rest of
 * the code at each `slow_down`. A poll that gets no answer waits and tries again until the code's own expiry.
 */
class DeviceCodePoller(
    private val poll: suspend (String) -> PollResult,
    private val now: () -> Long = System::currentTimeMillis,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    suspend fun await(code: DeviceCode): DeviceCodeOutcome {
        val expiresAt = now() + code.expiresIn * 1000L
        var intervalMs = code.interval * 1000L
        while (true) {
            wait(intervalMs)
            if (now() >= expiresAt) return DeviceCodeOutcome.Expired
            when (val result = poll(code.deviceCode)) {
                is PollResult.Approved -> return DeviceCodeOutcome.Approved(result.grant)
                PollResult.Expired -> return DeviceCodeOutcome.Expired
                PollResult.Denied -> return DeviceCodeOutcome.Denied
                PollResult.SlowDown -> intervalMs += SLOW_DOWN_MS
                PollResult.Pending, PollResult.Unreachable -> Unit
            }
        }
    }

    private companion object {
        const val SLOW_DOWN_MS = 5_000L
    }
}

/** The code in two groups of three, as the watch shows it and the user types it. */
fun spacedUserCode(code: String): String = code.filterNot { it.isWhitespace() || it == '-' }.let {
    if (it.length == 6) "${it.take(3)} ${it.drop(3)}" else it
}
