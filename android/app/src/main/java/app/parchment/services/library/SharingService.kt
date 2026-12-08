package app.parchment.services.library

import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.SignedFederationEnvelope
import app.parchment.types.Collection
import app.parchment.types.EncryptedPoints
import app.parchment.types.IncomingShare
import app.parchment.types.IncomingShares
import app.parchment.types.OutgoingShare
import app.parchment.types.OutgoingShares
import app.parchment.types.PublicLink
import app.parchment.types.ShareResource
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A new share's request body; the envelope is always sent, since without it the recipient never sees the share. */
class NewShare(
    val recipientHandle: String,
    val resourceId: String,
    val role: String,
    val encryptedData: String,
    val nonce: String,
    val federation: SignedFederationEnvelope? = null,
)

/**
 * The web's sharing.service.ts, plus the collection rekey and public-link endpoints. Stateless: the server is the
 * authority on who has access, so callers refetch after every change.
 */
class SharingService(private val api: ApiClient) {
    suspend fun sharesFor(server: String, collectionId: String): List<OutgoingShare> =
        api.get<OutgoingShares>("sharing/outgoing/${ShareResource.COLLECTION}/$collectionId", server).shares

    suspend fun outgoing(server: String): List<OutgoingShare> = api.get<OutgoingShares>("sharing/outgoing", server).shares

    suspend fun incoming(server: String): List<IncomingShare> = api.get<IncomingShares>("sharing/incoming", server).shares

    suspend fun create(server: String, share: NewShare) {
        val body = buildJsonObject {
            put("recipientHandle", share.recipientHandle)
            put("resourceType", ShareResource.COLLECTION)
            put("resourceId", share.resourceId)
            put("role", share.role)
            put("encryptedData", share.encryptedData)
            put("nonce", share.nonce)
            share.federation?.let {
                put("federationSignature", it.signature)
                put("federationNonce", it.nonce)
                put("federationTimestamp", it.timestamp)
            }
        }
        api.send("POST", "sharing", body.toString(), server)
    }

    suspend fun updateRole(server: String, shareId: String, role: String) {
        api.send("PATCH", "sharing/$shareId", buildJsonObject { put("role", role) }.toString(), server)
    }

    suspend fun revoke(server: String, shareId: String) {
        api.send("POST", "sharing/$shareId/revoke", server = server)
    }

    suspend fun encryptedPoints(server: String, collectionId: String) =
        api.get<EncryptedPoints>("library/collections/$collectionId/encrypted-points", server).points

    suspend fun rotateKey(server: String, collectionId: String, payload: JsonObject): Collection =
        api.post("library/collections/$collectionId/rotate-key", payload.toString(), server)

    suspend fun changeScheme(server: String, collectionId: String, payload: JsonObject): Collection =
        api.post("library/collections/$collectionId/change-scheme", payload.toString(), server)

    suspend fun createCollectionLink(server: String, collectionId: String): PublicLink =
        api.post("library/collections/$collectionId/public-link", server = server)

    suspend fun revokeCollectionLink(server: String, collectionId: String) {
        api.send("DELETE", "library/collections/$collectionId/public-link", server = server)
    }
}
