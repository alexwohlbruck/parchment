package app.parchment.lib.library

import app.parchment.lib.identity.CollectionKeySource
import app.parchment.lib.identity.CollectionMetadata
import app.parchment.lib.identity.CollectionPoint
import app.parchment.lib.identity.CollectionShare
import app.parchment.lib.identity.CollectionShareGrant
import app.parchment.lib.identity.CryptoEnvelope
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.RandomSource
import app.parchment.lib.identity.ShareRecipient
import app.parchment.lib.identity.sealForRecipients
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.CollectionScheme
import app.parchment.types.EncryptedPoint
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The payloads of the web's collection-rotation.service.ts and collection-scheme-switch.service.ts.

/** A point or the metadata wouldn't open under the current key, so nothing may be sent: it would be lost. */
class CollectionUnreadableException : Exception("A record in this collection won't open with its current key")

/** What every rekey of a private collection needs: its owner's seed and encryption key, and who it's shared with. */
class RekeyInputs(
    val collection: Collection,
    val ownerUserId: String,
    val seed: ByteArray,
    val ownerEncryptionPrivateKey: ByteArray,
    val recipients: List<ShareRecipient>,
    val random: RandomSource = RandomSource.Secure,
)

object CollectionRekey {
    /** `POST …/rotate-key`: metadata and every point re-sealed at version + 1 under the same ids, and the new key for each remaining recipient. */
    fun rotation(inputs: RekeyInputs, points: List<EncryptedPoint>, revokeHandles: List<String>): JsonObject = with(inputs) {
        val oldVersion = collection.metadataKeyVersion
        val newVersion = oldVersion + 1
        val oldKey = KeyDerivation.collectionKey(seed, collection.id, oldVersion)
        val newKey = KeyDerivation.collectionKey(seed, collection.id, newVersion)
        val plaintexts = points.map { point -> point.id to openOrAbort { CryptoEnvelope.openString(point.encryptedData, oldKey, aad(point.id)) } }
        val metadata = collection.metadataEncrypted?.let { envelope ->
            openOrAbort { LibraryCrypto.openCollectionMetadata(envelope, CollectionKeySource.Seed(seed), ownerUserId, collection.id, oldVersion) }
        }
        JsonObject(
            linkedMapOf(
                "newMetadataEncrypted" to JsonPrimitive(metadata?.let { sealMetadata(it, newVersion) } ?: ""),
                "newMetadataKeyVersion" to JsonPrimitive(newVersion),
                "newEncryptedPoints" to JsonArray(plaintexts.map { (id, plaintext) -> pointRow(id, CryptoEnvelope.sealString(plaintext, newKey, aad(id), random)) }),
                "updatedShareEnvelopes" to envelopes(CollectionShareGrant(collection.id, CollectionScheme.USER_E2EE, newKey, newVersion)),
                "revokeRecipientHandles" to JsonArray(revokeHandles.map(::JsonPrimitive)),
            ),
        )
    }

    /** Shareable → private: each bookmark becomes a point under its own id, sealed at version + 1. [collection] must be hydrated. */
    fun toPrivate(inputs: RekeyInputs, bookmarks: List<Bookmark>): JsonObject = with(inputs) {
        val newVersion = collection.metadataKeyVersion + 1
        val newKey = KeyDerivation.collectionKey(seed, collection.id, newVersion)
        val points = bookmarks.map { bookmark ->
            val point = CollectionPoint(bookmark.externalIds, bookmark.name, bookmark.address, bookmark.lat, bookmark.lng, bookmark.icon, bookmark.iconPack, bookmark.iconColor, bookmark.frequentType)
            pointRow(bookmark.id, LibraryCrypto.sealCollectionPoint(point, bookmark.id, CollectionKeySource.Seed(seed), ownerUserId, collection.id, newVersion, random))
        }
        schemeChange(
            collection,
            linkedMapOf(
                "targetScheme" to JsonPrimitive(CollectionScheme.USER_E2EE),
                "newMetadataEncrypted" to JsonPrimitive(sealMetadata(metadataOf(collection), newVersion)),
                "newMetadataKeyVersion" to JsonPrimitive(newVersion),
                "newEncryptedPoints" to JsonArray(points),
                "updatedShareEnvelopes" to envelopes(CollectionShareGrant(collection.id, CollectionScheme.USER_E2EE, newKey, newVersion)),
            ),
        )
    }

    /** Private → shareable: every point opened into a plain bookmark under its id; envelopes re-sealed without a key. */
    fun toShareable(inputs: RekeyInputs, points: List<EncryptedPoint>): JsonObject = with(inputs) {
        val version = collection.metadataKeyVersion
        val bookmarks = points.map { row ->
            val point = openOrAbort { LibraryCrypto.openCollectionPoint(row.encryptedData, row.id, CollectionKeySource.Seed(seed), ownerUserId, collection.id, version) }
            JsonObject(
                linkedMapOf(
                    "id" to JsonPrimitive(row.id),
                    "externalIds" to JsonObject(point.externalIds.mapValues { JsonPrimitive(it.value) }),
                    "name" to JsonPrimitive(point.name),
                    "address" to (point.address?.let(::JsonPrimitive) ?: JsonNull),
                    "lat" to JsonPrimitive(point.lat),
                    "lng" to JsonPrimitive(point.lng),
                    "icon" to JsonPrimitive(point.icon),
                    "iconPack" to JsonPrimitive(point.iconPack),
                    "iconColor" to JsonPrimitive(point.iconColor),
                    "frequentType" to (point.frequentType?.let(::JsonPrimitive) ?: JsonNull),
                ),
            )
        }
        schemeChange(
            collection,
            linkedMapOf(
                "targetScheme" to JsonPrimitive(CollectionScheme.SERVER_KEY),
                "metadata" to metadataOf(collection).toJson(),
                "newMetadataKeyVersion" to JsonPrimitive(version + 1),
                "newBookmarks" to JsonArray(bookmarks),
                "updatedShareEnvelopes" to envelopes(CollectionShareGrant(collection.id, CollectionScheme.SERVER_KEY)),
            ),
        )
    }

    private fun RekeyInputs.aad(pointId: String) = LibraryCrypto.collectionPointAad(collection.id, pointId, ownerUserId)

    private fun RekeyInputs.sealMetadata(metadata: CollectionMetadata, version: Int) =
        LibraryCrypto.sealCollectionMetadata(metadata, CollectionKeySource.Seed(seed), ownerUserId, collection.id, version, random)

    private fun RekeyInputs.envelopes(grant: CollectionShareGrant): JsonArray =
        JsonArray(CollectionShare.sealForRecipients(grant, ownerEncryptionPrivateKey, recipients, random).map { it.toJson() })

    private fun metadataOf(collection: Collection) =
        CollectionMetadata(collection.name, collection.description, collection.icon, collection.iconPack, collection.iconColor)

    /** The row's `updatedAt` guards the switch, so a change made meanwhile gets 409 instead of being overwritten. */
    private fun schemeChange(collection: Collection, fields: LinkedHashMap<String, JsonElement>): JsonObject {
        if (collection.updatedAt.isNotEmpty()) fields["expectedUpdatedAt"] = JsonPrimitive(collection.updatedAt)
        return JsonObject(fields)
    }

    private fun pointRow(id: String, encryptedData: String) =
        JsonObject(linkedMapOf("id" to JsonPrimitive(id), "encryptedData" to JsonPrimitive(encryptedData), "nonce" to JsonPrimitive("")))

    private inline fun <T> openOrAbort(open: () -> T): T = try {
        open()
    } catch (e: Exception) {
        throw CollectionUnreadableException()
    }
}
