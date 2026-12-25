package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

// Mirror server/src/types/library.types.ts and the web's types/library.types.ts. Dates are ISO strings.

object CollectionScheme {
    const val SERVER_KEY = "server-key"
    const val USER_E2EE = "user-e2ee"
}

object CollectionRole {
    const val OWNER = "owner"
    const val EDITOR = "editor"
    const val VIEWER = "viewer"
}

/** `bookmarks.preset_type`. */
object FrequentType {
    const val HOME = "home"
    const val WORK = "work"
    const val SCHOOL = "school"
    const val CUSTOM = "custom"
    val ALL = listOf(HOME, WORK, SCHOOL, CUSTOM)
}

@Serializable
data class ShareEnvelope(val encryptedData: String, val nonce: String = "")

/** A collection as one user sees it (`CollectionWithAccess`), plus the client-only [locked]. */
@Serializable
data class Collection(
    val id: String,
    val userId: String = "",
    val scheme: String = CollectionScheme.SERVER_KEY,
    val isPublic: Boolean = false,
    val name: String? = null,
    val description: String? = null,
    val icon: String? = null,
    val iconPack: String? = null,
    val iconColor: String? = null,
    val metadataEncrypted: String? = null,
    val metadataKeyVersion: Int = 1,
    val publicToken: String? = null,
    val publicRole: String? = null,
    val resharingPolicy: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    val archivedAt: String? = null,
    val role: String? = null,
    val shareEnvelope: ShareEnvelope? = null,
    val senderHandle: String? = null,
    /** `GET /library/collections/:id` only: the shareable places in it. */
    val bookmarks: List<Bookmark>? = null,
    /** The metadata is encrypted and this device can't open it. */
    @Transient val locked: Boolean = false,
) {
    val isPrivate: Boolean get() = scheme == CollectionScheme.USER_E2EE
}

/** A shareable saved place (`BookmarkWithCollections`). [collectionIds] is most recently added first, null when unknown. */
@Serializable
data class Bookmark(
    val id: String,
    val externalIds: Map<String, String> = emptyMap(),
    val name: String = "",
    val address: String? = null,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val icon: String = "map-pin",
    val iconPack: String = "lucide",
    val iconColor: String = "#F43F5E",
    val frequentType: String? = null,
    val userId: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
    val collectionIds: List<String>? = null,
)

/** A place in a private collection after decryption (`DecryptedPoint`). */
data class DecryptedPoint(
    val id: String,
    val collectionId: String,
    val externalIds: Map<String, String>,
    val name: String,
    val address: String?,
    val lat: Double,
    val lng: Double,
    val icon: String,
    val iconPack: String,
    val iconColor: String,
    val frequentType: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

/** One row of `GET /library/collections/:id/encrypted-points`. */
@Serializable
data class EncryptedPoint(
    val id: String,
    val collectionId: String,
    val userId: String = "",
    val encryptedData: String,
    val nonce: String = "",
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class EncryptedPoints(val points: List<EncryptedPoint> = emptyList())

/** `PUT` / `DELETE /library/collections/:id/archive`. */
@Serializable
data class ArchiveState(val id: String, val archivedAt: String? = null)
