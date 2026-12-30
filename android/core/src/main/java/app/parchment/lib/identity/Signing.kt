package app.parchment.lib.identity

import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Ed25519Verify
import java.security.GeneralSecurityException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/identity/signing.ts.

object Signing {
    /** Ed25519 over the UTF-8 message, as base64. Deterministic, so it matches the vectors. */
    fun sign(message: String, privateSeed: ByteArray): String = Base64Text.encode(signBytes(message.encodeToByteArray(), privateSeed))

    fun signBytes(message: ByteArray, privateSeed: ByteArray): ByteArray = Ed25519Sign(privateSeed).sign(message)

    fun verify(message: String, signature: String, publicKey: ByteArray): Boolean = try {
        Ed25519Verify(publicKey).verify(Base64Text.decode(signature), message.encodeToByteArray())
        true
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    /** `{"type":"<type>"` then the payload's members, canonicalised, then `}`. */
    fun buildSignableMessage(type: String, payload: Map<String, JsonElement>): String {
        if ("type" in payload) throw NonCanonicalJsonException("A v1 payload cannot have a type key")
        val canonical = CanonicalJson.canonicalize(JsonObject(payload)) as JsonObject
        return JsJson.stringify(JsonObject(mapOf("type" to JsonPrimitive(type)) + canonical))
    }

    /** Unsigned lexicographic order; a prefix sorts first. */
    fun compareBytes(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return a.size - b.size
    }
}
