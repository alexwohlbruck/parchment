package app.parchment.lib.identity

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FederationTest {
    @Test
    fun signsTheCanonicalV2Envelope() {
        val keys = KeyDerivation.allKeys(ByteArray(32) { 7 })
        val payload = JsonObject(mapOf("resourceType" to JsonPrimitive("collection"), "role" to JsonPrimitive("viewer")))
        val signed = Federation.sign("RESOURCE_SHARE", "me@a.app", "you@b.app", payload, keys.signing.privateKey, { ByteArray(it) { 1 } }, now = 0)
        assertEquals("1970-01-01T00:00:00.000Z", signed.timestamp)
        assertEquals(Base64Text.encode(ByteArray(16) { 1 }), signed.nonce)
        val message = CanonicalJson.buildClientSignableV2(
            JsonObject(
                mapOf(
                    "protocol_version" to JsonPrimitive(2), "message_type" to JsonPrimitive("RESOURCE_SHARE"), "message_version" to JsonPrimitive(1),
                    "from" to JsonPrimitive("me@a.app"), "to" to JsonPrimitive("you@b.app"), "nonce" to JsonPrimitive(signed.nonce),
                    "timestamp" to JsonPrimitive(signed.timestamp), "payload" to payload,
                ),
            ),
        )
        assertTrue(Signing.verify(message, signed.signature, keys.signing.publicKey))
    }
}
