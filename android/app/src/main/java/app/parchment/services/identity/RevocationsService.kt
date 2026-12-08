package app.parchment.services.identity

import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.RevocationItem
import app.parchment.types.PendingRevocations
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The web's revocations.service.ts: revocations an identity reset queued on the server, which only the user can sign. */
class RevocationsService(private val api: ApiClient) {
    suspend fun pending(server: String): List<String> =
        api.get<PendingRevocations>("users/me/revocations/pending", server).revocations.map { it.peerHandle }

    suspend fun flush(server: String, items: List<RevocationItem>) {
        api.send("POST", "users/me/revocations/flush", flushBody(items), server)
    }

    companion object {
        fun flushBody(items: List<RevocationItem>): String = buildJsonObject {
            put(
                "items",
                JsonArray(
                    items.map {
                        buildJsonObject {
                            put("peerHandle", it.peerHandle)
                            put("signature", it.signature)
                            put("nonce", it.nonce)
                            put("timestamp", it.timestamp)
                            put("messageVersion", it.messageVersion)
                        }
                    },
                ),
            )
        }.toString()
    }
}
