package app.parchment.lib.identity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// The web's lib/identity/passkey-prf.ts, plus reading PRF values out of WebAuthn JSON (passkey-prf-support.ts).

/** One passkey's recovery slot: the seed wrapped under its PRF output, signed by the identity. */
data class WrappedKmSlot(val credentialId: String, val wrappedKm: String, val wrapAlgo: String, val slotSignature: String)

object PasskeyPrf {
    const val WRAP_ALGO = "aes-256-gcm-prf-v1"
    private const val WRAP_KEY_CONTEXT = "parchment-prf-wrap-v1"

    /** The app's one PRF salt; the server sends the same value as `extensions.prf.eval.first`. */
    val prfSalt: ByteArray = hkdf("parchment".encodeToByteArray(), "parchment-prf-salt-v2")
        get() = field.copyOf()

    fun wrapKey(prfOutput: ByteArray): ByteArray {
        require(prfOutput.size >= 16) { "PRF output too short" }
        return hkdf(prfOutput, WRAP_KEY_CONTEXT)
    }

    private fun wrapAad(userId: String, credentialId: String) = Aad(userId, "wrapped-master-key", credentialId, WRAP_KEY_CONTEXT)

    private fun signable(userId: String, credentialId: String, wrappedKm: String, wrapAlgo: String) =
        Signing.buildSignableMessage(
            "wrapped-km-slot",
            mapOf(
                "userId" to JsonPrimitive(userId),
                "credentialId" to JsonPrimitive(credentialId),
                "wrappedKm" to JsonPrimitive(wrappedKm),
                "wrapAlgo" to JsonPrimitive(wrapAlgo),
            ),
        )

    /** The wrapped plaintext is the seed's base64 text, not its raw bytes. */
    fun buildSlot(
        seed: ByteArray,
        prfOutput: ByteArray,
        userId: String,
        credentialId: String,
        identitySigningPrivateKey: ByteArray,
        random: RandomSource = RandomSource.Secure,
    ): WrappedKmSlot {
        val wrappedKm = CryptoEnvelope.sealString(Base64Text.encode(seed), wrapKey(prfOutput), wrapAad(userId, credentialId), random)
        val signature = Signing.sign(signable(userId, credentialId, wrappedKm, WRAP_ALGO), identitySigningPrivateKey)
        return WrappedKmSlot(credentialId, wrappedKm, WRAP_ALGO, signature)
    }

    fun verifySlot(slot: WrappedKmSlot, userId: String, identitySigningPublicKey: ByteArray): Boolean =
        Signing.verify(signable(userId, slot.credentialId, slot.wrappedKm, slot.wrapAlgo), slot.slotSignature, identitySigningPublicKey)

    /** Unwraps a slot whose signature the caller has already verified with [verifySlot]. */
    fun unwrapSlot(slot: WrappedKmSlot, prfOutput: ByteArray, userId: String): ByteArray {
        if (slot.wrapAlgo != WRAP_ALGO) throw EnvelopeException("Unsupported wrap algorithm ${slot.wrapAlgo}")
        val seed = Base64Text.decode(CryptoEnvelope.openString(slot.wrappedKm, wrapKey(prfOutput), wrapAad(userId, slot.credentialId)))
        if (seed.size != KeyDerivation.SEED_BYTES) throw EnvelopeException("Unwrapped seed has wrong length: ${seed.size}")
        return seed
    }

    /** `clientExtensionResults.prf.results.first` from a registration or assertion response, if the provider returned it. */
    fun outputFrom(responseJson: String): ByteArray? = text(responseJson, "clientExtensionResults", "prf", "results", "first")

    /** `extensions.prf.eval.first` from the server's WebAuthn options. */
    fun inputFrom(optionsJson: String): ByteArray? = text(optionsJson, "extensions", "prf", "eval", "first")

    private fun text(json: String, vararg path: String): ByteArray? {
        var node: Any? = runCatching { Json.parseToJsonElement(json) }.getOrNull()
        for (key in path) node = (node as? JsonObject)?.get(key)
        val value = (node as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Base64Text.decode(value) }.getOrNull()
    }
}
