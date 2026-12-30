package app.parchment.lib.identity

import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Ed25519Verify
import com.google.crypto.tink.subtle.X25519
import java.security.GeneralSecurityException

// The forward-secret half of the web's lib/identity/friend-encryption.ts (ECIES v2).

/** Who sent a share to whom, and the sender's `sentAt`, used exactly as sent. */
data class FriendShareBinding(val senderId: String, val recipientId: String, val relationshipId: String, val timestamp: String) {
    constructor(sender: String, recipient: String, timestamp: String) : this(sender, recipient, FriendShare.relationshipId(sender, recipient), timestamp)

    val aad: Aad
        get() {
            val sender = Handle.canonical(senderId)
            val recipient = Handle.canonical(recipientId)
            return Aad(recipient, FriendShare.RECORD_TYPE, Handle.canonical(relationshipId), "${FriendShare.KEY_CONTEXT}|from=$sender|to=$recipient|ts=$timestamp")
        }
}

class FriendShareException(message: String) : GeneralSecurityException(message)

object FriendShare {
    const val KEY_CONTEXT = "parchment-ecies-v1"
    const val RECORD_TYPE = "friend-share-v2"
    const val MAX_BLOB_LENGTH = 16_384
    private const val EPHEMERAL_BYTES = 32
    private const val SIGNATURE_BYTES = 64
    private const val ENVELOPE_MIN_BYTES = 2 + CryptoEnvelope.NONCE_BYTES + 16

    /** Both handles lowercased, sorted by UTF-16 code unit, joined with `::`. */
    fun relationshipId(a: String, b: String): String = listOf(Handle.canonical(a), Handle.canonical(b)).sorted().joinToString("::")

    /** Draws the 32-byte ephemeral key, then the envelope's 12-byte nonce. */
    fun encrypt(
        plaintext: String,
        signingPrivateKey: ByteArray,
        recipientEncryptionKey: ByteArray,
        binding: FriendShareBinding,
        random: RandomSource = RandomSource.Secure,
    ): String {
        val ephemeral = random.bytes(EPHEMERAL_BYTES)
        try {
            val ephemeralPub = X25519.publicFromPrivate(ephemeral)
            val key = hkdf(X25519.computeSharedSecret(ephemeral, recipientEncryptionKey), KEY_CONTEXT)
            val signed = ephemeralPub + CryptoEnvelope.seal(plaintext.encodeToByteArray(), key, binding.aad, random)
            return Base64Text.encode(signed + Ed25519Sign(signingPrivateKey).sign(signed))
        } finally {
            ephemeral.fill(0)
        }
    }

    /** Verifies the signature before any key agreement ([agree]), then opens the envelope. */
    fun decrypt(
        blob: String,
        encryptionPrivateKey: ByteArray,
        senderSigningKey: ByteArray,
        binding: FriendShareBinding,
        agree: (ByteArray, ByteArray) -> ByteArray = X25519::computeSharedSecret,
    ): String {
        val raw = try {
            Base64Text.decode(blob)
        } catch (_: IllegalArgumentException) {
            throw FriendShareException("Not base64")
        }
        if (raw.size < EPHEMERAL_BYTES + ENVELOPE_MIN_BYTES + SIGNATURE_BYTES) throw FriendShareException("Too short")
        val signed = raw.copyOfRange(0, raw.size - SIGNATURE_BYTES)
        val signature = raw.copyOfRange(raw.size - SIGNATURE_BYTES, raw.size)
        try {
            Ed25519Verify(senderSigningKey).verify(signature, signed)
        } catch (_: GeneralSecurityException) {
            throw FriendShareException("Bad signature")
        } catch (_: IllegalArgumentException) {
            throw FriendShareException("Bad signature")
        }
        val key = hkdf(agree(encryptionPrivateKey, signed.copyOfRange(0, EPHEMERAL_BYTES)), KEY_CONTEXT)
        return CryptoEnvelope.open(signed.copyOfRange(EPHEMERAL_BYTES, signed.size), key, binding.aad).decodeToString(throwOnInvalidSequence = true)
    }
}
