package app.parchment.types

import kotlinx.serialization.Serializable

// Mirror server/src/schema/friend-invitations.schema.ts, the friends and location controllers, and the web's
// friends.service.ts and location-share.service.ts.

@Serializable
data class FriendInvitation(
    val id: String,
    val fromHandle: String,
    val toHandle: String,
    val direction: String,
    val status: String = "pending",
    val createdAt: String? = null,
    val expiresAt: String? = null,
) {
    val isIncoming get() = direction == INCOMING

    /** The other person: who sent it, or who it went to. */
    val otherHandle get() = if (isIncoming) fromHandle else toHandle

    companion object {
        const val INCOMING = "incoming"
        const val OUTGOING = "outgoing"
    }
}

@Serializable
data class FriendInvitations(val invitations: List<FriendInvitation> = emptyList())

@Serializable
data class SentInvitation(val invitation: FriendInvitation)

/** `GET /friends/resolve/:handle`. */
@Serializable
data class RemoteUserInfo(val handle: String, val signingKey: String = "", val encryptionKey: String = "", val name: String? = null, val picture: String? = null)

@Serializable
data class KeySyncResult(val handle: String, val updated: Boolean = false, val error: String? = null)

@Serializable
data class KeySyncResults(val results: List<KeySyncResult> = emptyList())

/** Who sees the user's location, and until when (ISO, or null for until turned off). */
@Serializable
data class ShareConfig(val friendHandle: String, val enabled: Boolean = true, val expiresAt: String? = null)

@Serializable
data class ShareConfigs(val configs: List<ShareConfig> = emptyList())

/** One friend's latest location, sealed to this user; [nonce] is the sender's `sentAt`. */
@Serializable
data class EncryptedLocation(
    val id: String = "",
    val fromUserId: String = "",
    val senderHandle: String? = null,
    val encryptedLocation: String,
    val nonce: String,
    val updatedAt: String,
)

@Serializable
data class EncryptedLocations(val locations: List<EncryptedLocation> = emptyList())

@Serializable
data class OutgoingLocation(
    val forFriendHandle: String,
    val encryptedLocation: String,
    val nonce: String,
    /** The request this answers, required while the user lets friends check only on request. */
    val requestId: String? = null,
)

/** One item of `POST /location/e2ee/update`'s answer. */
@Serializable
data class BroadcastResult(val friendHandle: String, val stored: Boolean, val reason: String? = null)

@Serializable
data class BroadcastResults(val results: List<BroadcastResult> = emptyList())

@Serializable
data class LocationSharingSettings(val notifyOnLook: Boolean = false)

@Serializable
data class PendingRevocation(val id: String = "", val peerHandle: String, val createdAt: String? = null)

@Serializable
data class PendingRevocations(val revocations: List<PendingRevocation> = emptyList())
