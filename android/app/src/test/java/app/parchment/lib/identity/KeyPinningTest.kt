package app.parchment.lib.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPinningTest {
    private val seed = ByteArray(32) { it.toByte() }
    private fun pin(handle: String, signing: String = "s", encryption: String = "e", at: Long = 1, verified: Boolean = false) =
        FriendPin(handle, signing, encryption, at, verified)

    @Test
    fun comparesAgainstThePin() {
        assertEquals(PinDecision.Pinned, KeyPinning.comparePin(null, "s", "e"))
        assertEquals(PinDecision.Match, KeyPinning.comparePin(pin("a@x"), "s", "e"))
        assertEquals(PinDecision.Mismatch, KeyPinning.comparePin(pin("a@x"), "s", "other"))
    }

    @Test
    fun keysByLowercasedHandleKeepingTheOldestPin() {
        val pins = KeyPinning.normalizePins(listOf(pin("Ana@X", at = 5, verified = true), pin("ana@x", at = 2)))
        assertEquals(setOf("ana@x"), pins.keys)
        assertEquals(2L, pins.getValue("ana@x").firstSeenAt)
        assertTrue(pins.getValue("ana@x").verified)
    }

    @Test
    fun sealsUnderThePersonalKeyAndOpensBack() {
        val sealed = KeyPinning.seal(mapOf("ana@x" to pin("ana@x")), seed)
        assertEquals(pin("ana@x"), KeyPinning.open(sealed, seed).getValue("ana@x"))
    }

    @Test
    fun anotherSeedCantReadThePins() {
        val sealed = KeyPinning.seal(mapOf("ana@x" to pin("ana@x")), seed)
        assertThrows(PinStoreUnreadableException::class.java) { KeyPinning.open(sealed, ByteArray(32)) }
    }
}
