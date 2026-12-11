package app.parchment.services.identity

import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.PasskeyPrf
import app.parchment.types.WrappedKeySlot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class PasskeySlotServiceTest {
    private val seed = ByteArray(32) { (it * 7).toByte() }
    private val keys = KeyDerivation.allKeys(seed)
    private val signingKey = Base64Text.encode(keys.signing.publicKey)
    private val prf = ByteArray(32) { 3 }
    private val built = PasskeyPrf.buildSlot(seed, prf, "user-1", "cred-1", keys.signing.privateKey)
    private val slot = WrappedKeySlot(built.credentialId, built.wrappedKm, built.wrapAlgo, built.slotSignature)

    @Test
    fun `a genuine slot opens to the seed`() {
        assertArrayEquals(seed, PasskeySlotService.openSlot(slot, prf, "user-1", signingKey))
    }

    @Test
    fun `a changed signature byte is refused before unwrapping`() {
        val signature = Base64Text.decode(slot.slotSignature).also { it[0] = (it[0] + 1).toByte() }
        refuses(UnlockProblem.TamperedSlot) { PasskeySlotService.openSlot(slot.copy(slotSignature = Base64Text.encode(signature)), prf, "user-1", signingKey) }
        refuses(UnlockProblem.TamperedSlot) { PasskeySlotService.openSlot(slot, prf, "user-2", signingKey) }
    }

    @Test
    fun `a slot signed by keys that aren't the server's is refused`() {
        val other = KeyDerivation.allKeys(ByteArray(32) { 5 })
        refuses(UnlockProblem.TamperedSlot) { PasskeySlotService.openSlot(slot, prf, "user-1", Base64Text.encode(other.signing.publicKey)) }
    }

    private fun refuses(problem: UnlockProblem, block: () -> Unit) {
        try {
            block()
            fail("Expected $problem")
        } catch (e: UnlockException) {
            assertEquals(problem, e.problem)
        }
    }
}
