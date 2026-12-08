package app.parchment.lib.identity

import app.parchment.services.identity.RevocationsService
import java.security.GeneralSecurityException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22's byte formats beyond the vectors: tampering, the federation envelope, the pin store and the revocation flush. */
class FriendCryptoTest {
    private val alice = KeyDerivation.allKeys(hex("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"))
    private val bob = KeyDerivation.allKeys(hex("a0a1a2a3a4a5a6a7a8a9aaabacadaeafb0b1b2b3b4b5b6b7b8b9babbbcbdbebf"))
    private val binding = FriendShareBinding("alice@a.example", "bob@b.example", "2026-01-02T03:04:05.000Z")
    private val plaintext = """{"lat":1,"lng":2,"timestamp":3}"""

    private fun sealed() = FriendShare.encrypt(plaintext, alice.signing.privateKey, bob.encryption.publicKey, binding)

    private fun open(blob: String, binding: FriendShareBinding = this.binding, signer: ByteArray = alice.signing.publicKey) =
        FriendShare.decrypt(blob, bob.encryption.privateKey, signer, binding)

    @Test
    fun roundTripsAndBindsCaseInsensitively() {
        assertEquals(plaintext, open(sealed(), FriendShareBinding("Alice@A.example", "BOB@b.example", binding.timestamp)))
    }

    @Test
    fun everyFlippedByteFails() {
        val raw = Base64Text.decode(sealed())
        for (index in raw.indices) {
            val tampered = raw.copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() }
            assertThrows(GeneralSecurityException::class.java) { open(Base64Text.encode(tampered)) }
        }
    }

    @Test
    fun aChangedBindingFails() {
        val blob = sealed()
        listOf(
            FriendShareBinding("mallory@a.example", "bob@b.example", binding.timestamp),
            FriendShareBinding("alice@a.example", "carol@b.example", binding.timestamp),
            FriendShareBinding("alice@a.example", "bob@b.example", "2026-01-02T03:04:06.000Z"),
        ).forEach { changed -> assertThrows(GeneralSecurityException::class.java) { open(blob, changed) } }
    }

    @Test
    fun anotherKeysSignatureFailsBeforeAnyKeyAgreement() {
        val forged = FriendShare.encrypt("{}", bob.signing.privateKey, bob.encryption.publicKey, binding)
        var agreed = false
        val error = assertThrows(FriendShareException::class.java) {
            FriendShare.decrypt(forged, bob.encryption.privateKey, alice.signing.publicKey, binding) { _, _ -> agreed = true; ByteArray(32) }
        }
        assertEquals("Bad signature", error.message)
        assertFalse(agreed)
        assertThrows(FriendShareException::class.java) { open(Base64Text.encode(ByteArray(125))) }
    }

    @Test
    fun theWebsBlobOpensAndOurBlobMatchesItByteForByte() {
        val random = queue(listOf(hex("606162636465666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f"), hex("232425262728292a2b2c2d2e")))
        val location = """{"lat":40.7128,"lng":-74.006,"accuracy":12,"timestamp":1767323045000}"""
        val web = "Z13VdO13iTELPS52gfN5C0ZsdzsVIf7PNld5WDcepS8CASMkJSYnKCkqKywtLobmZZvz7eAzSaIgu0U3xn2zAf32rdGsBuFKtueaigiyvLwUlcwdtRewEihgM5L8bfjWyfDsetUXt/KNzyjNYyKF2FHtZCLyZGkk9afKuvgtoUVuzpnFCDaW5HmkF3ubp6HyeYucmHSAlZ4HKmzc9qX23s8pqIuvWRA0YT+sDJgNYJM1xWZ5deD0c9x5zvw9Tek3GsYG"
        assertEquals(location, open(web))
        assertEquals(web, FriendShare.encrypt(location, alice.signing.privateKey, bob.encryption.publicKey, binding, random))
    }

    @Test
    fun federationEnvelopeSignsTheV2Signable() {
        val envelope = Federation.sign(
            FederationMessage.FRIEND_INVITE, "alice@a.example", "bob@b.example",
            signingPrivateKey = alice.signing.privateKey, random = queue(listOf(hex("000102030405060708090a0b0c0d0e0f"))), now = 1_767_323_045_000,
        )
        assertEquals("AAECAwQFBgcICQoLDA0ODw==", envelope.nonce)
        assertEquals("2026-01-02T03:04:05.000Z", envelope.timestamp)
        val message = """{"from":"alice@a.example","message_type":"FRIEND_INVITE","message_version":1,"nonce":"AAECAwQFBgcICQoLDA0ODw==","payload":{},"protocol_version":2,"timestamp":"2026-01-02T03:04:05.000Z","to":"bob@b.example"}"""
        assertTrue(Signing.verify(message, envelope.signature, alice.signing.publicKey))
    }

    @Test
    fun pinStoreKeepsTheWebsFieldOrderAndShape() {
        val pin = FriendPin("Bob@B.example", "s", "e", 1_767_323_045_000, verified = true)
        assertEquals("""{"handle":"Bob@B.example","signingKey":"s","encryptionKey":"e","firstSeenAt":1767323045000,"verified":true}""", JsJson.stringify(pin.toJson()))
        val seed = ByteArray(32) { 7 }
        val stored = Json.parseToJsonElement(KeyPinning.seal(mapOf("bob@b.example" to pin), seed)).jsonObject
        assertEquals(setOf("ciphertext", "nonce", "version"), stored.keys)
        assertEquals(1, stored.getValue("version").jsonPrimitive.int)
        assertEquals(12, Base64Text.decode(stored.getValue("nonce").jsonPrimitive.content).size)
        assertEquals(pin, KeyPinning.open(stored.toString(), seed)["bob@b.example"])
        assertThrows(PinStoreUnreadableException::class.java) { KeyPinning.open(stored.toString(), ByteArray(32) { 8 }) }
    }

    @Test
    fun revocationFlushSignsEachPeer() {
        val items = Revocations.items(listOf("bob@b.example", "carol@c.example"), "alice@a.example", alice.signing.privateKey)
        val body = Json.parseToJsonElement(RevocationsService.flushBody(items)).jsonObject.getValue("items").jsonArray.map { it.jsonObject }
        assertEquals(listOf("bob@b.example", "carol@c.example"), body.map { it.getValue("peerHandle").jsonPrimitive.content })
        for (item in body) {
            assertEquals(1, item.getValue("messageVersion").jsonPrimitive.int)
            val message = CanonicalJson.canonicalJson(
                Json.parseToJsonElement(
                    """{"protocol_version":2,"message_type":"RELATIONSHIP_REVOKE","message_version":1,"from":"alice@a.example","to":"${item.getValue("peerHandle").jsonPrimitive.content}","nonce":"${item.getValue("nonce").jsonPrimitive.content}","timestamp":"${item.getValue("timestamp").jsonPrimitive.content}","payload":{}}""",
                ),
            )
            assertTrue(Signing.verify(message, item.getValue("signature").jsonPrimitive.content, alice.signing.publicKey))
        }
    }

    private fun queue(chunks: List<ByteArray>): RandomSource {
        val pending = ArrayDeque(chunks)
        return RandomSource { size -> pending.removeFirst().also { check(it.size == size) } }
    }

    private fun hex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
