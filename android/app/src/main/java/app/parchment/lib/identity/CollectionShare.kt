package app.parchment.lib.identity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

// The web's lib/identity/collection-share.ts.

/** [key] is present only for `user-e2ee` collections, at [keyVersion]. */
class CollectionShareGrant(val collectionId: String, val scheme: String, val key: ByteArray? = null, val keyVersion: Int? = null)

object CollectionShare {
    private const val CONTEXT = "parchment-share-collection-v1"

    fun seal(
        share: CollectionShareGrant,
        ownerPrivateKey: ByteArray,
        recipientPublicKey: ByteArray,
        random: RandomSource = RandomSource.Secure,
    ): SealedPair {
        val payload = JsonObject(
            buildMap {
                put("collectionId", JsonPrimitive(share.collectionId))
                put("scheme", JsonPrimitive(share.scheme))
                share.key?.let {
                    put("key", JsonPrimitive(Base64Text.encode(it)))
                    put("keyVersion", JsonPrimitive(share.keyVersion ?: 1))
                }
            },
        )
        return FriendEncryption.encryptForFriend(JsJson.stringify(payload), ownerPrivateKey, recipientPublicKey, CONTEXT, random)
    }

    /** The caller drops a grant whose [CollectionShareGrant.collectionId] doesn't match the row it came with. */
    fun open(envelope: SealedPair, recipientPrivateKey: ByteArray, senderPublicKey: ByteArray): CollectionShareGrant {
        val text = FriendEncryption.decryptFromFriend(envelope.ciphertext, envelope.nonce, recipientPrivateKey, senderPublicKey, CONTEXT)
        val payload = Json.parseToJsonElement(text).jsonObject
        fun string(name: String) = (payload[name] as? JsonPrimitive)?.contentOrNull
        val key = string("key")?.let(Base64Text::decode)
        return CollectionShareGrant(
            collectionId = string("collectionId").orEmpty(),
            scheme = string("scheme").orEmpty(),
            key = key,
            keyVersion = if (key != null) (payload["keyVersion"] as? JsonPrimitive)?.intOrNull ?: 1 else null,
        )
    }
}
