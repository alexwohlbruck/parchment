package app.parchment.lib.identity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CryptoEnvelopeTest {
    private val key = ByteArray(32) { it.toByte() }
    private val aad = Aad("user", "record", "id", "context")
    private val envelope = CryptoEnvelope.seal("hello".encodeToByteArray(), key, aad)

    private fun rejects(bytes: ByteArray, withAad: Aad = aad, withKey: ByteArray = key) {
        assertThrows(EnvelopeException::class.java) { CryptoEnvelope.open(bytes, withKey, withAad) }
    }

    @Test
    fun roundTrips() {
        assertEquals("hello", CryptoEnvelope.open(envelope, key, aad).decodeToString())
    }

    @Test
    fun rejectsShortVersionAndAlgorithm() {
        rejects(envelope.copyOf(29))
        rejects(envelope.copyOf().also { it[0] = 0x01 })
        rejects(envelope.copyOf().also { it[1] = 0x02 })
    }

    @Test
    fun rejectsTamperingAndTheWrongAadOrKey() {
        rejects(envelope.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() })
        rejects(envelope, aad.copy(recordId = "other"))
        rejects(envelope, withKey = ByteArray(32))
    }

    @Test
    fun emptyAadFieldsAreTwoZeroBytes() {
        assertArrayEquals(ByteArray(8), Aad("", "", "", "").encode())
    }

    @Test
    fun aadFieldOver65535BytesIsAnError() {
        assertThrows(EnvelopeException::class.java) { Aad("x".repeat(65_536), "", "", "").encode() }
        assertEquals(65_537 + 6, Aad("x".repeat(65_535), "", "", "").encode().size)
    }

    @Test
    fun keysMustBe32Bytes() {
        assertThrows(EnvelopeException::class.java) { CryptoEnvelope.seal(ByteArray(1), ByteArray(16), aad) }
    }

    @Test
    fun prfValuesAreReadFromWebAuthnJson() {
        val response = """{"clientExtensionResults":{"prf":{"enabled":true,"results":{"first":"AAECAw"}}}}"""
        assertArrayEquals(byteArrayOf(0, 1, 2, 3), PasskeyPrf.outputFrom(response))
        assertNull(PasskeyPrf.outputFrom("""{"clientExtensionResults":{"prf":{"enabled":true}}}"""))
        assertArrayEquals(PasskeyPrf.prfSalt, PasskeyPrf.inputFrom("""{"extensions":{"prf":{"eval":{"first":"${Base64Text.encodeUrl(PasskeyPrf.prfSalt)}"}}}}"""))
    }

    @Test
    fun tamperedSlotSignatureFailsVerification() {
        val seed = ByteArray(32) { 7 }
        val identity = KeyDerivation.signingKeyPair(seed)
        val slot = PasskeyPrf.buildSlot(seed, ByteArray(32) { 9 }, "user", "cred", identity.privateKey)
        val bytes = Base64Text.decode(slot.slotSignature).also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertEquals(false, PasskeyPrf.verifySlot(slot.copy(slotSignature = Base64Text.encode(bytes)), "user", identity.publicKey))
        assertEquals(false, PasskeyPrf.verifySlot(slot, "someone-else", identity.publicKey))
    }

    @Test
    fun seedWrapOpensOnlyWithTheSameSecretAndDevice() {
        val seed = ByteArray(32) { 3 }
        val sealed = SeedWrap.seal(seed, byteArrayOf(1, 2, 3), "device-1")
        assertArrayEquals(seed, SeedWrap.open(sealed, byteArrayOf(1, 2, 3), "device-1"))
        assertThrows(EnvelopeException::class.java) { SeedWrap.open(sealed, byteArrayOf(1, 2, 4), "device-1") }
        assertThrows(EnvelopeException::class.java) { SeedWrap.open(sealed, byteArrayOf(1, 2, 3), "device-2") }
    }
}
