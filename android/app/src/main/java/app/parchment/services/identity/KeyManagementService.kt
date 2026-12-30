package app.parchment.services.identity

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.identity.SealedTransferPayload
import app.parchment.lib.identity.rotation.SealedRow
import app.parchment.types.Collection
import app.parchment.types.EncryptedPoints
import app.parchment.types.PersonalBlobEnvelope
import java.net.URLEncoder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class KmVersion(val kmVersion: Int)

@Serializable
private data class BlobEntry(val blobType: String, val kmVersion: Int = 1)

@Serializable
private data class BlobList(val blobs: List<BlobEntry> = emptyList())

@Serializable
private data class SealedRecordRow(val id: String, val metadataEncrypted: String? = null, val bodyEncrypted: String? = null)

@Serializable
data class TransferSessionStart(val sessionId: String, val expiresAt: String = "")

/** `GET /device-transfer/:id`: the sender's half is null until it uploads. */
@Serializable
data class TransferSession(
    val sessionId: String = "",
    val receiverEphemeralPub: String = "",
    val senderEphemeralPub: String? = null,
    val sealedSeed: String? = null,
    val senderSignature: String? = null,
) {
    val payload: SealedTransferPayload?
        get() = if (senderEphemeralPub != null && sealedSeed != null && senderSignature != null) SealedTransferPayload(senderEphemeralPub, sealedSeed, senderSignature) else null
}

/** The rotation commit lost its race: another device rotated first. */
class RotationConflictException : Exception("Another device rotated the keys first")

/** The server refused the commit (422) with [serverMessage]. */
class RotationRefusedException(val serverMessage: String?) : Exception(serverMessage)

/**
 * The endpoints of 13i: the key-version commit and the reads it needs (key-rotation.service.ts), device transfer
 * (device-transfer.service.ts) and reset (identity-reset.service.ts). Each call names its account's [server].
 */
class KeyManagementService(private val api: ApiClient) {
    suspend fun kmVersion(server: String): Int = api.get<KmVersion>("users/me/km-version", server).kmVersion

    /** Each blob's envelope; one that vanished between the list and the read is skipped. */
    suspend fun blobs(server: String): List<Pair<String, String>> = api.get<BlobList>("users/me/blobs", server).blobs.mapNotNull { entry ->
        val response = try {
            api.request("GET", "users/me/blobs/${URLEncoder.encode(entry.blobType, Charsets.UTF_8.name())}", server = server)
        } catch (e: ApiException) {
            if (e.status == 404) return@mapNotNull null
            throw e
        }
        if (response.status == 204 || response.body.isBlank()) return@mapNotNull null
        entry.blobType to json.decodeFromString(PersonalBlobEnvelope.serializer(), response.body).encryptedBlob
    }

    suspend fun ownedCollections(server: String): List<Collection> = api.get("library/collections", server)

    suspend fun points(server: String, collectionId: String) =
        api.get<EncryptedPoints>("library/collections/$collectionId/encrypted-points", server).points

    suspend fun sealedRows(server: String, path: String): List<SealedRow> =
        api.get<List<SealedRecordRow>>(path, server).map { SealedRow(it.id, it.metadataEncrypted, it.bodyEncrypted) }

    /** One transaction; 409 and 422 become their own exceptions. Returns the new key version. */
    suspend fun commit(server: String, body: Map<String, JsonElement>): Int = try {
        api.post<KmVersion>("users/me/km-version/commit", JsonObject(body).toString(), server).kmVersion
    } catch (e: ApiException) {
        when (e.status) {
            409 -> throw RotationConflictException()
            422 -> throw RotationRefusedException(e.serverMessage)
            else -> throw e
        }
    }

    suspend fun startTransfer(server: String, receiverEphemeralPub: String): TransferSessionStart =
        api.post("device-transfer", buildJsonObject { put("receiverEphemeralPub", receiverEphemeralPub) }.toString(), server)

    /** 425 until the sender uploads; the caller keeps polling on that. */
    suspend fun transferSession(server: String, sessionId: String): TransferSession = api.get("device-transfer/$sessionId", server)

    suspend fun uploadTransfer(server: String, sessionId: String, payload: SealedTransferPayload) {
        val body = buildJsonObject {
            put("senderEphemeralPub", payload.senderEphemeralPub)
            put("sealedSeed", payload.sealedSeed)
            put("senderSignature", payload.senderSignature)
        }
        api.send("POST", "device-transfer/$sessionId/upload", body.toString(), server)
    }

    suspend fun cancelTransfer(server: String, sessionId: String) {
        api.send("DELETE", "device-transfer/$sessionId", server = server)
    }

    /** `{ method: "passkey", options }` or `{ method: "email" }`. */
    suspend fun resetStepUp(server: String, email: Boolean): JsonObject =
        api.post("users/me/identity/reset/step-up", (if (email) buildJsonObject { put("method", "email") } else buildJsonObject {}).toString(), server)

    /** [proof] carries `code` or `passkey`. */
    suspend fun reset(server: String, proof: Map<String, JsonElement>) {
        val body = JsonObject(mapOf("confirm" to kotlinx.serialization.json.JsonPrimitive("erase-all-my-data")) + proof)
        api.send("POST", "users/me/identity/reset", body.toString(), server)
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
