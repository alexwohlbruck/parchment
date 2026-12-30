package app.parchment.lib.watch

import app.parchment.lib.friends.LocationData
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.CollectionKeySource
import app.parchment.lib.identity.CryptoEnvelope
import app.parchment.lib.identity.FriendShare
import app.parchment.lib.identity.FriendShareBinding
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.place.savedPlaceId
import app.parchment.lib.time.parseIsoMillis
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray

/** A row of `GET /location/e2ee/friends`. */
@Serializable
data class EncryptedFriendLocation(
    val id: String,
    val fromUserId: String = "",
    val senderHandle: String? = null,
    val encryptedLocation: String,
    val nonce: String,
    val updatedAt: String,
)

/** A private collection's row as the watch reads it from `GET /library/collections` or `…/shared-with-me`. */
@Serializable
data class SealedCollectionRow(
    val id: String,
    val scheme: String = "",
    val userId: String = "",
    val metadataEncrypted: String? = null,
    val metadataKeyVersion: Int = 1,
    val archivedAt: String? = null,
    val senderHandle: String? = null,
) {
    val isPrivate get() = scheme == "user-e2ee"
}

/** A row of `GET /library/collections/:id/encrypted-points`. */
@Serializable
data class EncryptedPointRow(val id: String, val encryptedData: String)

/**
 * What the watch opens for itself with 31m's keys: friends' locations, private collections and synced recents. Anything
 * that won't open is left out, never shown as ciphertext.
 */
object WatchPrivateData {
    const val PLACES_BLOB = "recent-places"
    private const val RECENTS_MAX = 20

    /** Only friends whose signing key the phone pinned; each location is checked against it before it's opened. */
    fun friends(rows: List<EncryptedFriendLocation>, keys: WatchKeyBundle): List<WatchFriend> = rows.mapNotNull { row ->
        val friend = row.senderHandle?.let(keys::friendKey) ?: return@mapNotNull null
        val updatedAt = parseIsoMillis(row.updatedAt) ?: return@mapNotNull null
        val text = runCatching {
            FriendShare.decrypt(
                row.encryptedLocation, Base64Text.decode(keys.encryptionPrivateKey), Base64Text.decode(friend.signingKey),
                FriendShareBinding(friend.handle, keys.handle, row.nonce),
            )
        }.getOrNull() ?: return@mapNotNull null
        val location = LocationData.parse(text) ?: return@mapNotNull null
        WatchFriend(
            friend.handle, friend.name?.ifBlank { null } ?: Handle.alias(friend.handle), location.lat, location.lng, location.accuracy, updatedAt,
            battery = location.battery?.let { (it * 100).roundToInt() },
        )
    }

    fun collectionName(row: SealedCollectionRow, keys: WatchKeyBundle): String? {
        val envelope = row.metadataEncrypted ?: return null
        val key = keys.collectionKey(row.id, row.metadataKeyVersion) ?: return null
        return runCatching {
            LibraryCrypto.openCollectionMetadata(envelope, CollectionKeySource.Key(Base64Text.decode(key.key)), key.ownerId, row.id, key.version).name
        }.getOrNull()?.ifBlank { null }
    }

    fun places(points: List<EncryptedPointRow>, row: SealedCollectionRow, keys: WatchKeyBundle): List<WatchPlace> {
        val key = keys.collectionKey(row.id, row.metadataKeyVersion) ?: return emptyList()
        val source = CollectionKeySource.Key(Base64Text.decode(key.key))
        return points.mapNotNull { point ->
            val opened = runCatching { LibraryCrypto.openCollectionPoint(point.encryptedData, point.id, source, key.ownerId, row.id, key.version) }.getOrNull()
                ?: return@mapNotNull null
            WatchPlace(point.id, opened.name, opened.lat, opened.lng, path = savedPlaceId(opened.externalIds)?.let { "/place/$it" })
        }
    }

    /** Private collections the keys open, with their places: unarchived ones with a name and at least one place. */
    fun collections(rows: List<SealedCollectionRow>, points: Map<String, List<EncryptedPointRow>>, keys: WatchKeyBundle): List<WatchCollection> =
        rows.filter { it.isPrivate && it.archivedAt == null }.mapNotNull { row ->
            val name = collectionName(row, keys) ?: return@mapNotNull null
            val places = places(points[row.id].orEmpty(), row, keys).ifEmpty { return@mapNotNull null }
            WatchCollection(row.id, name, places, sharedBy = row.senderHandle?.let(Handle::alias), writable = false)
        }

    /** A personal blob (13d's recents), opened with the personal key. */
    fun blob(envelope: String, type: String, keys: WatchKeyBundle): JsonElement? = runCatching {
        Json.parseToJsonElement(CryptoEnvelope.openString(envelope, Base64Text.decode(keys.personalKey), LibraryCrypto.personalBlobAad(keys.userId, type)))
    }.getOrNull()

    /** 13d's synced places, newest first: transit lines and places without a point left out. */
    fun recents(blob: JsonElement?): List<WatchRecent> {
        val entries = runCatching { (blob as JsonObject)["entries"]!!.jsonArray.mapNotNull { it as? JsonObject } }.getOrNull().orEmpty()
        fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
        return entries.sortedByDescending { it.number("at") ?: 0.0 }.mapNotNull { entry ->
            val id = entry.text("id") ?: return@mapNotNull null
            if (id.startsWith("transit-route/")) return@mapNotNull null
            WatchRecent("place", entry.text("title") ?: return@mapNotNull null, entry.text("subtitle"), entry.number("lat") ?: return@mapNotNull null,
                entry.number("lng") ?: return@mapNotNull null)
        }.take(RECENTS_MAX)
    }
}
