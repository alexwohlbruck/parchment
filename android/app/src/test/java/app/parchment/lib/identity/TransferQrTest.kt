package app.parchment.lib.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TransferQrTest {
    @Test
    fun encodesTheWebsPayloadAndReadsItBack() {
        val payload = TransferQrPayload("sess-1", "cHVi")
        assertEquals("""{"v":1,"sessionId":"sess-1","receiverPub":"cHVi"}""", TransferQr.encode(payload))
        assertEquals(payload, TransferQr.parse(TransferQr.encode(payload)))
    }

    @Test
    fun namesWhatsWrongWithAScan() {
        fun problem(text: String) = assertThrows(TransferQrException::class.java) { TransferQr.parse(text) }.problem
        assertEquals(TransferQrProblem.Invalid, problem("https://example.com"))
        assertEquals(TransferQrProblem.Invalid, problem("""{"v":2,"sessionId":"s","receiverPub":"p"}"""))
        assertEquals(TransferQrProblem.Missing, problem("""{"v":1,"sessionId":"s"}"""))
        assertEquals(TransferQrProblem.Missing, problem("""{"v":1,"sessionId":"","receiverPub":"p"}"""))
    }

    @Test
    fun bothSidesDeriveTheSameCodeAndTheSeedOpens() {
        val seed = ByteArray(32) { it.toByte() }
        val identity = KeyDerivation.signingKeyPair(seed)
        val receiverPrivate = ByteArray(32) { 9 }
        val receiverPublic = KeyDerivation.x25519PublicKey(receiverPrivate)
        val senderPrivate = ByteArray(32) { 5 }
        val senderPublic = KeyDerivation.x25519PublicKey(senderPrivate)
        val sealed = DeviceTransfer.sealSeed(seed, senderPrivate, senderPublic, receiverPublic, "sess", identity.privateKey)
        val opened = DeviceTransfer.openSeed(sealed, receiverPrivate, receiverPublic, "sess", identity.publicKey)
        assertEquals(seed.toList(), opened.toList())
        assertEquals(DeviceTransfer.deriveSas(receiverPublic, senderPublic, "sess"), DeviceTransfer.deriveSas(senderPublic, receiverPublic, "sess"))
        assertThrows(EnvelopeException::class.java) { DeviceTransfer.openSeed(sealed, receiverPrivate, receiverPublic, "sess", KeyDerivation.signingKeyPair(ByteArray(32)).publicKey) }
    }
}
