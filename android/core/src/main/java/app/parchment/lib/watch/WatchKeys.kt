package app.parchment.lib.watch

import app.parchment.lib.identity.Aad
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.CryptoEnvelope
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.RandomSource
import app.parchment.lib.identity.Signing
import app.parchment.lib.identity.hkdf
import com.google.crypto.tink.subtle.X25519
import java.security.GeneralSecurityException
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

/**
 * The read keys a phone hands its watch (31m): enough to open friends' locations, private collections and synced
 * recents. Never the seed, never the signing key. Keys are base64, as they cross the link.
 */
@Serializable
data class WatchKeyBundle(
    val userId: String,
    val handle: String,
    val encryptionPrivateKey: String,
    val personalKey: String,
    val metadataKey: String,
    val collectionKeys: List<CollectionKey> = emptyList(),
    val friendKeys: List<FriendKey> = emptyList(),
    val kmVersion: Int,
) {
    /** The collection's owner is who its envelopes are bound to. */
    @Serializable
    data class CollectionKey(val collectionId: String, val version: Int, val key: String, val ownerId: String)

    /** A friend's signing key as the phone pinned it. */
    @Serializable
    data class FriendKey(val handle: String, val name: String? = null, val signingKey: String)

    fun collectionKey(collectionId: String, version: Int) = collectionKeys.firstOrNull { it.collectionId == collectionId && it.version == version }

    fun friendKey(handle: String) = friendKeys.firstOrNull { Handle.same(it.handle, handle) }

    companion object {
        /** Derived from the seed on the phone; the seed itself stays there. */
        fun fromSeed(
            seed: ByteArray,
            userId: String,
            handle: String,
            collectionKeys: List<CollectionKey>,
            friendKeys: List<FriendKey>,
            kmVersion: Int,
        ) = WatchKeyBundle(
            userId, handle,
            Base64Text.encode(KeyDerivation.encryptionKeyPair(seed).privateKey),
            Base64Text.encode(KeyDerivation.personalKey(seed)),
            Base64Text.encode(KeyDerivation.metadataKey(seed)),
            collectionKeys, friendKeys, kmVersion,
        )
    }
}

/** A sealed bundle as it crosses the paired link, or the switch turned off. */
@Serializable
data class WatchKeyEnvelope(
    val senderEphemeralPub: String = "",
    val sealed: String = "",
    val signature: String = "",
    val revoked: Boolean = false,
)

/** Why a watch drops its keys. */
enum class WatchKeyWipe { signedOut, sessionRevoked, unpaired, turnedOff, keysRotated }

class WatchKeysException(val reason: Reason) : GeneralSecurityException(reason.name) {
    enum class Reason { badSignature, wrongIdentity, unreadable }
}

/**
 * Sealing and opening the bundle, after 13i's device transfer: an ephemeral X25519 key per bundle, HKDF, the v2 envelope
 * bound to the watch and both keys, and an Ed25519 signature the watch checks against the published identity.
 */
object WatchKeys {
    const val KEY_CONTEXT = "parchment-watch-keys-v1"
    const val RECORD_TYPE = "watch-key-bundle"
    private val json = Json { ignoreUnknownKeys = true }

    fun seal(
        bundle: WatchKeyBundle,
        receiverPublicKey: ByteArray,
        deviceId: String,
        identitySigningKey: ByteArray,
        random: RandomSource = RandomSource.Secure,
    ): WatchKeyEnvelope {
        val ephemeral = random.bytes(32)
        try {
            val sender = Base64Text.encode(X25519.publicFromPrivate(ephemeral))
            val receiver = Base64Text.encode(receiverPublicKey)
            val key = hkdf(X25519.computeSharedSecret(ephemeral, receiverPublicKey), KEY_CONTEXT)
            val sealed = CryptoEnvelope.sealString(json.encodeToString(WatchKeyBundle.serializer(), bundle), key, aad(deviceId, receiver, sender), random)
            return WatchKeyEnvelope(sender, sealed, Signing.sign(signable(deviceId, receiver, sender, sealed), identitySigningKey))
        } finally {
            ephemeral.fill(0)
        }
    }

    /** Checks the signature before any key agreement, then that the encryption key opened is the published one. */
    fun open(
        envelope: WatchKeyEnvelope,
        receiverPrivateKey: ByteArray,
        deviceId: String,
        identitySigningKey: ByteArray,
        identityEncryptionKey: ByteArray,
    ): WatchKeyBundle {
        val receiver = Base64Text.encode(X25519.publicFromPrivate(receiverPrivateKey))
        if (!Signing.verify(signable(deviceId, receiver, envelope.senderEphemeralPub, envelope.sealed), envelope.signature, identitySigningKey)) {
            throw WatchKeysException(WatchKeysException.Reason.badSignature)
        }
        val bundle = runCatching {
            val key = hkdf(X25519.computeSharedSecret(receiverPrivateKey, Base64Text.decode(envelope.senderEphemeralPub)), KEY_CONTEXT)
            json.decodeFromString(WatchKeyBundle.serializer(), CryptoEnvelope.openString(envelope.sealed, key, aad(deviceId, receiver, envelope.senderEphemeralPub)))
        }.getOrElse { throw WatchKeysException(WatchKeysException.Reason.unreadable) }
        if (!X25519.publicFromPrivate(Base64Text.decode(bundle.encryptionPrivateKey)).contentEquals(identityEncryptionKey)) {
            throw WatchKeysException(WatchKeysException.Reason.wrongIdentity)
        }
        return bundle
    }

    /** Keys from before a rotation open nothing new, so they go. */
    fun isCurrent(bundle: WatchKeyBundle, serverKmVersion: Int?) = (serverKmVersion ?: 1) == bundle.kmVersion

    private fun aad(deviceId: String, receiver: String, sender: String) = Aad(deviceId, RECORD_TYPE, "$receiver|$sender", KEY_CONTEXT)

    private fun signable(deviceId: String, receiver: String, sender: String, sealed: String): String {
        val digest = Base64Text.encode(MessageDigest.getInstance("SHA-256").digest(sealed.encodeToByteArray()))
        return Signing.buildSignableMessage(
            RECORD_TYPE,
            mapOf(
                "deviceId" to JsonPrimitive(deviceId), "receiverPub" to JsonPrimitive(receiver),
                "senderEphemeralPub" to JsonPrimitive(sender), "sealedDigest" to JsonPrimitive(digest),
            ),
        )
    }
}

/** Where the watch's secrets live: a Keystore-sealed store on the watch, a map in tests. */
interface WatchSecrets {
    fun read(key: String): String?
    fun write(key: String, value: String)
    fun remove(key: String)
}

/**
 * The watch's half of 31m: a link key the phone seals bundles to, and the bundle once opened. [canKeepSecrets] is false
 * without a secure lock screen, and then nothing is stored. A wipe drops both, so a bundle sealed before it can't be
 * opened after.
 */
class WatchKeyVault(
    private val secrets: WatchSecrets,
    private val canKeepSecrets: () -> Boolean,
    private val random: RandomSource = RandomSource.Secure,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Announced to the phone; null without a secure lock screen. */
    @Synchronized
    fun linkPublicKey(): ByteArray? {
        if (!canKeepSecrets()) return null
        val private = secrets.read(LINK)?.let(Base64Text::decode) ?: random.bytes(32).also { secrets.write(LINK, Base64Text.encode(it)) }
        return X25519.publicFromPrivate(private)
    }

    val bundle: WatchKeyBundle?
        @Synchronized get() = secrets.read(BUNDLE)?.let { runCatching { json.decodeFromString(WatchKeyBundle.serializer(), it) }.getOrNull() }

    @Synchronized
    fun store(envelope: WatchKeyEnvelope, deviceId: String, identitySigningKey: ByteArray, identityEncryptionKey: ByteArray): WatchKeyBundle {
        if (!canKeepSecrets()) throw WatchKeysException(WatchKeysException.Reason.unreadable)
        val receiver = secrets.read(LINK)?.let(Base64Text::decode) ?: throw WatchKeysException(WatchKeysException.Reason.unreadable)
        val bundle = WatchKeys.open(envelope, receiver, deviceId, identitySigningKey, identityEncryptionKey)
        secrets.write(BUNDLE, json.encodeToString(WatchKeyBundle.serializer(), bundle))
        return bundle
    }

    @Synchronized
    fun wipe() {
        secrets.remove(BUNDLE)
        secrets.remove(LINK)
    }

    private companion object {
        const val LINK = "watch-keys:link"
        const val BUNDLE = "watch-keys:bundle"
    }
}
