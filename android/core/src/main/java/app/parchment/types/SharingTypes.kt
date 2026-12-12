package app.parchment.types

import kotlinx.serialization.Serializable

// Mirror server/src/schema/shares.schema.ts, the friends controller and the web's sharing.service.ts.

/** One row of `GET /friends`. The keys are base64 and null until the friend has an identity. */
@Serializable
data class Friendship(
    val id: String,
    val userId: String = "",
    val friendHandle: String,
    val friendSigningKey: String? = null,
    val friendEncryptionKey: String? = null,
    val friendName: String? = null,
    val friendPicture: String? = null,
    val status: String = "accepted",
    val establishedAt: String? = null,
    val createdAt: String = "",
    /** They let friends check only on request (20h-d), and share with the user. */
    val locationOnRequest: Boolean = false,
)

@Serializable
data class Friendships(val friends: List<Friendship> = emptyList())

object ShareStatus {
    const val PENDING = "pending"
    const val ACCEPTED = "accepted"
    const val REVOKED = "revoked"
    val LIVE = setOf(PENDING, ACCEPTED)
}

object ShareResource {
    const val COLLECTION = "collection"
}

/** A share this user made. [recipientUserId] is null for a friend on another server. */
@Serializable
data class OutgoingShare(
    val id: String,
    val userId: String = "",
    val recipientHandle: String,
    val recipientUserId: String? = null,
    val resourceType: String,
    val resourceId: String,
    val role: String = CollectionRole.VIEWER,
    val status: String = ShareStatus.PENDING,
    val createdAt: String = "",
)

@Serializable
data class OutgoingShares(val shares: List<OutgoingShare> = emptyList())

/** A share made to this user, with the envelope its sender sealed. */
@Serializable
data class IncomingShare(
    val id: String,
    val senderHandle: String,
    val resourceType: String,
    val resourceId: String = "",
    val encryptedData: String = "",
    val nonce: String = "",
    val status: String = "",
)

@Serializable
data class IncomingShares(val shares: List<IncomingShare> = emptyList())

/** `POST …/public-link`. */
@Serializable
data class PublicLink(val publicToken: String, val publicRole: String? = null)

/** `GET /public/collections/:token`: the collection without its owner, and its places. */
@Serializable
data class PublicCollectionPage(val collection: Collection, val bookmarks: List<Bookmark> = emptyList())

/** `GET /public/canvases/:token`: a shareable canvas with its body. */
@Serializable
data class PublicCanvasPage(val canvas: SavedCanvas)

/** `GET /public/routes/:token`. */
@Serializable
data class PublicRoutePage(val route: SavedRoute)
