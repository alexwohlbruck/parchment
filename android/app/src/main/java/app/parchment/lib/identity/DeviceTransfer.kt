package app.parchment.lib.identity

import com.google.crypto.tink.subtle.X25519
import java.math.BigInteger
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/identity/device-transfer.ts; the flow around it is 13i's.

data class SealedTransferPayload(val senderEphemeralPub: String, val sealedSeed: String, val senderSignature: String)

object DeviceTransfer {
    private const val TRANSFER_KEY_CONTEXT = "parchment-device-transfer-v1"
    private const val SAS_CONTEXT = "parchment-device-sas-v1"

    /** The 6-digit matching number both screens show; the same whichever side computes it. */
    fun deriveSas(receiverPub: ByteArray, senderPub: ByteArray, sessionId: String): String {
        val digest = hkdf(lowerFirst(receiverPub, senderPub) + sessionId.encodeToByteArray(), SAS_CONTEXT.encodeToByteArray(), 4)
        return (BigInteger(1, digest).toLong() % 1_000_000).toString().padStart(6, '0')
    }

    private fun aad(receiverPub: String, senderPub: String, sessionId: String) =
        Aad(sessionId, "device-transfer", "$receiverPub|$senderPub", TRANSFER_KEY_CONTEXT)

    private fun signable(sessionId: String, receiverPub: String, senderPub: String) = Signing.buildSignableMessage(
        "device-transfer",
        mapOf(
            "sessionId" to JsonPrimitive(sessionId),
            "receiverEphemeralPub" to JsonPrimitive(receiverPub),
            "senderEphemeralPub" to JsonPrimitive(senderPub),
        ),
    )

    private fun transferKey(myPrivate: ByteArray, theirPublic: ByteArray) =
        hkdf(X25519.computeSharedSecret(myPrivate, theirPublic), TRANSFER_KEY_CONTEXT)

    fun sealSeed(
        seed: ByteArray,
        senderEphemeralPrivate: ByteArray,
        senderEphemeralPublic: ByteArray,
        receiverEphemeralPublic: ByteArray,
        sessionId: String,
        senderIdentityPrivateKey: ByteArray,
        random: RandomSource = RandomSource.Secure,
    ): SealedTransferPayload {
        val senderPub = Base64Text.encode(senderEphemeralPublic)
        val receiverPub = Base64Text.encode(receiverEphemeralPublic)
        val sealedSeed = CryptoEnvelope.sealString(
            Base64Text.encode(seed),
            transferKey(senderEphemeralPrivate, receiverEphemeralPublic),
            aad(receiverPub, senderPub, sessionId),
            random,
        )
        val signature = Signing.sign(signable(sessionId, receiverPub, senderPub), senderIdentityPrivateKey)
        return SealedTransferPayload(senderPub, sealedSeed, signature)
    }

    fun openSeed(
        payload: SealedTransferPayload,
        receiverEphemeralPrivate: ByteArray,
        receiverEphemeralPublic: ByteArray,
        sessionId: String,
        senderIdentityPublicKey: ByteArray,
    ): ByteArray {
        val receiverPub = Base64Text.encode(receiverEphemeralPublic)
        if (!Signing.verify(signable(sessionId, receiverPub, payload.senderEphemeralPub), payload.senderSignature, senderIdentityPublicKey)) {
            throw EnvelopeException("Sender signature invalid")
        }
        val seed = Base64Text.decode(
            CryptoEnvelope.openString(
                payload.sealedSeed,
                transferKey(receiverEphemeralPrivate, Base64Text.decode(payload.senderEphemeralPub)),
                aad(receiverPub, payload.senderEphemeralPub, sessionId),
            ),
        )
        if (seed.size != KeyDerivation.SEED_BYTES) throw EnvelopeException("Unsealed seed has wrong length: ${seed.size}")
        return seed
    }
}

/** The 12-digit safety number for two signing keys, from the web's lib/identity/key-pinning.ts. */
object KeyPinning {
    fun deriveSafetyNumber(signingKeyA: String, signingKeyB: String): String {
        val digest = hkdf(lowerFirst(Base64Text.decode(signingKeyA), Base64Text.decode(signingKeyB)), "parchment-safety-v1".encodeToByteArray(), 8)
        val digits = BigInteger(1, digest).mod(BigInteger.TEN.pow(12)).toString().padStart(12, '0')
        return digits.chunked(3).joinToString(" ")
    }
}

private fun lowerFirst(a: ByteArray, b: ByteArray) = if (Signing.compareBytes(a, b) <= 0) a + b else b + a
