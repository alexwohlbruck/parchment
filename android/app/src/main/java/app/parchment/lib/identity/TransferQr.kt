package app.parchment.lib.identity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

// The QR a receiving device shows in the web's TransferIdentityDialog.

data class TransferQrPayload(val sessionId: String, val receiverPub: String)

enum class TransferQrProblem(val key: String) {
    Invalid("settings.identity.transferDevice.errors.invalidQr"),
    Missing("settings.identity.transferDevice.errors.missingQrData"),
}

class TransferQrException(val problem: TransferQrProblem) : Exception(problem.name)

object TransferQr {
    private const val VERSION = 1

    fun encode(payload: TransferQrPayload): String = JsJson.stringify(
        JsonObject(linkedMapOf("v" to JsonPrimitive(VERSION), "sessionId" to JsonPrimitive(payload.sessionId), "receiverPub" to JsonPrimitive(payload.receiverPub))),
    )

    /** Not JSON or another version is [TransferQrProblem.Invalid]; no session or key is [TransferQrProblem.Missing]. */
    fun parse(text: String): TransferQrPayload {
        val json = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: throw TransferQrException(TransferQrProblem.Invalid)
        if ((json["v"] as? JsonPrimitive)?.intOrNull != VERSION) throw TransferQrException(TransferQrProblem.Invalid)
        val sessionId = (json["sessionId"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
        val receiverPub = (json["receiverPub"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
        if (sessionId == null || receiverPub == null) throw TransferQrException(TransferQrProblem.Missing)
        return TransferQrPayload(sessionId, receiverPub)
    }
}
