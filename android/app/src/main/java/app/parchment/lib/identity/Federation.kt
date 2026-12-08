package app.parchment.lib.identity

import app.parchment.lib.time.isoString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's signFederationEnvelope (identity.service.ts): a v2 message the peer server verifies.

class SignedFederationEnvelope(val signature: String, val nonce: String, val timestamp: String)

/** The friendship actions the user signs; each goes with an empty payload. */
object FederationMessage {
    const val FRIEND_INVITE = "FRIEND_INVITE"
    const val FRIEND_ACCEPT = "FRIEND_ACCEPT"
    const val FRIEND_REJECT = "FRIEND_REJECT"
    const val RELATIONSHIP_REVOKE = "RELATIONSHIP_REVOKE"
}

object Federation {
    const val PROTOCOL_VERSION = 2
    private const val NONCE_BYTES = 16

    fun sign(
        messageType: String,
        from: String,
        to: String,
        payload: JsonObject = JsonObject(emptyMap()),
        signingPrivateKey: ByteArray,
        random: RandomSource = RandomSource.Secure,
        now: Long = System.currentTimeMillis(),
    ): SignedFederationEnvelope {
        val nonce = Base64Text.encode(random.bytes(NONCE_BYTES))
        val timestamp = isoString(now)
        val message = CanonicalJson.buildClientSignableV2(
            JsonObject(
                mapOf(
                    "protocol_version" to JsonPrimitive(PROTOCOL_VERSION),
                    "message_type" to JsonPrimitive(messageType),
                    "message_version" to JsonPrimitive(1),
                    "from" to JsonPrimitive(from),
                    "to" to JsonPrimitive(to),
                    "nonce" to JsonPrimitive(nonce),
                    "timestamp" to JsonPrimitive(timestamp),
                    "payload" to payload,
                ),
            ),
        )
        return SignedFederationEnvelope(Signing.sign(message, signingPrivateKey), nonce, timestamp)
    }
}
