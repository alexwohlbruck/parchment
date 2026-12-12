package app.parchment.types

import kotlinx.serialization.Serializable

// Mirror the server's identity controllers. Keys are base64.

/** `GET /users/me/identity`. */
@Serializable
data class Identity(
    val handle: String? = null,
    val signingKey: String? = null,
    val encryptionKey: String? = null,
    val kmVersion: Int = 1,
    val domain: String = "",
)

/** One row of `GET /users/me/wrapped-keys`. */
@Serializable
data class WrappedKeySlot(
    val credentialId: String,
    val wrappedKm: String,
    val wrapAlgo: String,
    val slotSignature: String,
    val createdAt: String? = null,
    val lastUsedAt: String? = null,
)

@Serializable
data class WrappedKeySlots(val slots: List<WrappedKeySlot> = emptyList())

/** `PATCH /users/me/alias`. */
@Serializable
data class AliasUpdate(val alias: String, val handle: String)

/** `GET /users/alias/check`. */
@Serializable
data class AliasAvailability(val available: Boolean)

/** `GET /users/me/blobs/:type`. */
@Serializable
data class PersonalBlobEnvelope(val encryptedBlob: String, val nonce: String = "", val kmVersion: Int = 1, val updatedAt: String? = null)

@Serializable
data class WrapSecret(val secret: String)
