package app.parchment.lib.identity.rotation

import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.CollectionKeySource
import app.parchment.lib.identity.CollectionShare
import app.parchment.lib.identity.CollectionShareGrant
import app.parchment.lib.identity.CryptoEnvelope
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.RandomSource
import app.parchment.lib.identity.SealedPair
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.types.Collection
import app.parchment.types.CollectionScheme
import app.parchment.types.EncryptedPoint
import app.parchment.types.IncomingShare
import app.parchment.types.OutgoingShare
import app.parchment.types.ShareResource
import app.parchment.types.ShareStatus
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's key-rotation.service.ts and lib/identity/rotation/rebuild-records.ts: everything sealed under the old seed,
// re-sealed under the new one, in memory, before anything is sent.

/** What a record that won't open was, for `friends.rotateKeys.errors.records.*`. [type] names a blob. */
enum class UnreadableRecord(val key: String) { Collection("collection"), SavedPlace("savedPlace"), Route("route"), Canvas("canvas"), Trip("trip"), Blob("blob") }

/** Something can't be carried to the new keys, so nothing was sent. */
sealed class RotationAbortedException(message: String) : Exception(message) {
    class Unreadable(val record: UnreadableRecord, val type: String? = null) : RotationAbortedException("Unreadable ${record.key}")
    class RemoteRecipients(val handles: List<String>) : RotationAbortedException("Remote recipients")
    class MissingFriendKey(val handle: String) : RotationAbortedException("Missing friend key")
}

/** A route, canvas or trip as listed: only its envelopes matter here. */
data class SealedRow(val id: String, val metadataEncrypted: String?, val bodyEncrypted: String?)

/** Everything the rotation reads, fetched up front. [friendKeys] maps canonical handles to trusted encryption keys. */
class RotationSource(
    val userId: String,
    val oldSeed: ByteArray,
    val newSeed: ByteArray,
    val blobs: List<Pair<String, String>>,
    val collections: List<Collection>,
    val points: Map<String, List<EncryptedPoint>>,
    val routes: List<SealedRow>,
    val canvases: List<SealedRow>,
    val trips: List<SealedRow>,
    val outgoing: List<OutgoingShare>,
    val incoming: List<IncomingShare>,
    val friendKeys: Map<String, ByteArray>,
    val random: RandomSource = RandomSource.Secure,
)

object RotationPlan {
    /** The commit's record fields (`blobs` through `incomingShares`); slots and keys are added by the caller. */
    fun prepare(source: RotationSource): Map<String, JsonElement> = with(source) {
        val newKeys = KeyDerivation.allKeys(newSeed)
        val oldKeys = KeyDerivation.allKeys(oldSeed)
        val privateCollections = collections.filter { it.scheme == CollectionScheme.USER_E2EE }
        linkedMapOf(
            "blobs" to JsonArray(blobs.map { (type, envelope) -> blob(type, envelope) }),
            "collections" to JsonArray(collections.filter { it.metadataEncrypted != null || it.scheme == CollectionScheme.USER_E2EE }.map { rebuildCollection(it) }),
            "routes" to JsonArray(routes.mapNotNull { record(it, SealedRecordKind.RouteMetadata, SealedRecordKind.RouteBody, UnreadableRecord.Route) }),
            "canvases" to JsonArray(canvases.mapNotNull { record(it, SealedRecordKind.CanvasMetadata, SealedRecordKind.CanvasBody, UnreadableRecord.Canvas) }),
            "trips" to JsonArray(trips.mapNotNull { record(it, SealedRecordKind.TripMetadata, SealedRecordKind.TripBody, UnreadableRecord.Trip) }),
            "shares" to JsonArray(outgoingShares(privateCollections, newKeys.encryption.privateKey)),
            "incomingShares" to JsonArray(incomingShares(oldKeys.encryption.privateKey, newKeys.encryption.privateKey)),
        )
    }

    private fun RotationSource.blob(type: String, envelope: String): JsonObject {
        val aad = LibraryCrypto.personalBlobAad(userId, type)
        val plaintext = readOrAbort(UnreadableRecord.Blob, type) { CryptoEnvelope.openString(envelope, KeyDerivation.personalKey(oldSeed), aad) }
        return obj("blobType" to type, "encryptedBlob" to CryptoEnvelope.sealString(plaintext, KeyDerivation.personalKey(newSeed), aad, random))
    }

    private fun RotationSource.rebuildCollection(row: Collection): JsonObject {
        val fields = linkedMapOf<String, JsonElement>("id" to JsonPrimitive(row.id))
        row.metadataEncrypted?.let { envelope ->
            val metadata = readOrAbort(UnreadableRecord.Collection) {
                LibraryCrypto.openCollectionMetadata(envelope, CollectionKeySource.Seed(oldSeed), userId, row.id, row.metadataKeyVersion)
            }
            fields["metadataEncrypted"] = JsonPrimitive(LibraryCrypto.sealCollectionMetadata(metadata, CollectionKeySource.Seed(newSeed), userId, row.id, row.metadataKeyVersion, random))
        }
        if (row.scheme == CollectionScheme.USER_E2EE) {
            fields["points"] = JsonArray(
                points[row.id].orEmpty().map { point ->
                    val opened = readOrAbort(UnreadableRecord.SavedPlace) {
                        LibraryCrypto.openCollectionPoint(point.encryptedData, point.id, CollectionKeySource.Seed(oldSeed), userId, row.id, row.metadataKeyVersion)
                    }
                    obj("id" to point.id, "encryptedData" to LibraryCrypto.sealCollectionPoint(opened, point.id, CollectionKeySource.Seed(newSeed), userId, row.id, row.metadataKeyVersion, random))
                },
            )
        }
        return JsonObject(fields)
    }

    private fun RotationSource.record(row: SealedRow, metadataKind: SealedRecordKind, bodyKind: SealedRecordKind, label: UnreadableRecord): JsonObject? {
        if (row.metadataEncrypted == null && row.bodyEncrypted == null) return null
        val fields = linkedMapOf<String, JsonElement>("id" to JsonPrimitive(row.id))
        readOrAbort(label) {
            row.metadataEncrypted?.let { fields["metadataEncrypted"] = JsonPrimitive(reseal(metadataKind, it, row.id)) }
            row.bodyEncrypted?.let { fields["bodyEncrypted"] = JsonPrimitive(reseal(bodyKind, it, row.id)) }
        }
        return JsonObject(fields)
    }

    private fun RotationSource.reseal(kind: SealedRecordKind, envelope: String, id: String) =
        LibraryCrypto.sealRecord(kind, LibraryCrypto.openRecord(kind, envelope, oldSeed, userId, id), newSeed, userId, id, random)

    /** Live shares of private collections, sealed with the new owner key and the new seed's collection key at the same version. */
    private fun RotationSource.outgoingShares(privateCollections: List<Collection>, newPrivateKey: ByteArray): List<JsonObject> {
        val byId = privateCollections.associateBy { it.id }
        val live = outgoing.filter { it.resourceType == ShareResource.COLLECTION && it.resourceId in byId && it.status in ShareStatus.LIVE }
        live.filter { it.recipientUserId == null }.map { it.recipientHandle }.takeIf { it.isNotEmpty() }?.let { throw RotationAbortedException.RemoteRecipients(it) }
        return live.map { share ->
            val recipientKey = friendKeys[share.recipientHandle.lowercase()] ?: throw RotationAbortedException.MissingFriendKey(share.recipientHandle)
            val collection = byId.getValue(share.resourceId)
            val version = collection.metadataKeyVersion
            val grant = CollectionShareGrant(collection.id, CollectionScheme.USER_E2EE, KeyDerivation.collectionKey(newSeed, collection.id, version), version)
            val sealed = CollectionShare.seal(grant, newPrivateKey, recipientKey, random)
            obj("id" to share.id, "encryptedData" to sealed.ciphertext, "nonce" to sealed.nonce)
        }
    }

    /** Collections shared with this user, re-sealed to their senders under the new key. One that won't open is left out. */
    private fun RotationSource.incomingShares(oldPrivateKey: ByteArray, newPrivateKey: ByteArray): List<JsonObject> =
        incoming.filter { it.resourceType == ShareResource.COLLECTION && it.status in ShareStatus.LIVE }.mapNotNull { share ->
            val senderKey = friendKeys[share.senderHandle.lowercase()] ?: return@mapNotNull null
            val grant = runCatching { CollectionShare.open(SealedPair(share.encryptedData, share.nonce), oldPrivateKey, senderKey) }.getOrNull() ?: return@mapNotNull null
            val sealed = CollectionShare.seal(grant, newPrivateKey, senderKey, random)
            obj("id" to share.id, "encryptedData" to sealed.ciphertext, "nonce" to sealed.nonce)
        }

    private inline fun <T> readOrAbort(record: UnreadableRecord, type: String? = null, read: () -> T): T = try {
        read()
    } catch (e: Exception) {
        throw RotationAbortedException.Unreadable(record, type)
    }

    private fun obj(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { it.first to JsonPrimitive(it.second) })

    /** The new public keys, as the commit names them. */
    fun publicKeys(newSeed: ByteArray): Map<String, JsonElement> = KeyDerivation.allKeys(newSeed).let {
        mapOf("signingKey" to JsonPrimitive(Base64Text.encode(it.signing.publicKey)), "encryptionKey" to JsonPrimitive(Base64Text.encode(it.encryption.publicKey)))
    }
}
