package app.parchment.lib.identity

import java.math.BigInteger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

// The web's lib/identity/key-pinning.ts: trust-on-first-use pins for friends' keys, sealed under the personal key.

/** A friend's keys as first seen. [verified] once the user compared safety numbers. */
data class FriendPin(val handle: String, val signingKey: String, val encryptionKey: String, val firstSeenAt: Long, val verified: Boolean = false) {
    fun toJson() = JsonObject(
        linkedMapOf(
            "handle" to JsonPrimitive(handle),
            "signingKey" to JsonPrimitive(signingKey),
            "encryptionKey" to JsonPrimitive(encryptionKey),
            "firstSeenAt" to JsonPrimitive(firstSeenAt),
            "verified" to JsonPrimitive(verified),
        ),
    )

    companion object {
        fun from(json: JsonObject): FriendPin? {
            fun text(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull
            return FriendPin(
                handle = text("handle") ?: return null,
                signingKey = text("signingKey") ?: return null,
                encryptionKey = text("encryptionKey") ?: return null,
                firstSeenAt = (json["firstSeenAt"] as? JsonPrimitive)?.longOrNull ?: 0,
                verified = (json["verified"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
        }
    }
}

enum class PinDecision { Pinned, Match, Mismatch }

/** The pin store exists but won't open: never treat it as empty. */
class PinStoreUnreadableException : Exception("Saved friend keys could not be read")

object KeyPinning {
    private const val ENVELOPE_VERSION = 1

    fun comparePin(existing: FriendPin?, signingKey: String, encryptionKey: String): PinDecision = when {
        existing == null -> PinDecision.Pinned
        existing.signingKey == signingKey && existing.encryptionKey == encryptionKey -> PinDecision.Match
        else -> PinDecision.Mismatch
    }

    /** Keys pins by canonical handle, keeping the oldest pin when two collide. */
    fun normalizePins(pins: Collection<FriendPin>): Map<String, FriendPin> {
        val normalized = linkedMapOf<String, FriendPin>()
        for (pin in pins) {
            val key = Handle.canonical(pin.handle)
            val other = normalized[key]
            if (other == null) {
                normalized[key] = pin
                continue
            }
            val (first, second) = if (other.firstSeenAt <= pin.firstSeenAt) other to pin else pin to other
            val sameKeys = comparePin(first, second.signingKey, second.encryptionKey) == PinDecision.Match
            normalized[key] = first.copy(verified = first.verified || (sameKeys && second.verified))
        }
        return normalized
    }

    /** `{ciphertext, nonce, version}`: the pins' JSON sealed with the personal key, no AAD. */
    fun seal(pins: Map<String, FriendPin>, seed: ByteArray, random: RandomSource = RandomSource.Secure): String {
        val sealed = FriendEncryption.encrypt(JsJson.stringify(JsonObject(pins.mapValues { it.value.toJson() })), KeyDerivation.personalKey(seed), random)
        return JsJson.stringify(
            JsonObject(linkedMapOf("ciphertext" to JsonPrimitive(sealed.ciphertext), "nonce" to JsonPrimitive(sealed.nonce), "version" to JsonPrimitive(ENVELOPE_VERSION))),
        )
    }

    /** Throws [PinStoreUnreadableException] when the envelope won't open or isn't a pin map. */
    fun open(envelope: String, seed: ByteArray): Map<String, FriendPin> = try {
        val sealed = Json.parseToJsonElement(envelope).jsonObject
        val text = FriendEncryption.decrypt(
            (sealed["ciphertext"] as JsonPrimitive).content,
            (sealed["nonce"] as JsonPrimitive).content,
            KeyDerivation.personalKey(seed),
        )
        normalizePins(Json.parseToJsonElement(text).jsonObject.values.mapNotNull { (it as? JsonObject)?.let(FriendPin::from) })
    } catch (e: Exception) {
        throw PinStoreUnreadableException()
    }

    /** The 12-digit safety number for two signing keys, the same from either side. */
    fun deriveSafetyNumber(signingKeyA: String, signingKeyB: String): String {
        val digest = hkdf(lowerFirst(Base64Text.decode(signingKeyA), Base64Text.decode(signingKeyB)), "parchment-safety-v1".encodeToByteArray(), 8)
        val digits = BigInteger(1, digest).mod(BigInteger.TEN.pow(12)).toString().padStart(12, '0')
        return digits.chunked(3).joinToString(" ")
    }
}
