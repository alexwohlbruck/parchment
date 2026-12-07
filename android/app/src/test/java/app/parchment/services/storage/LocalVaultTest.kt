package app.parchment.services.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalVaultTest {
    private val plaintext = "Fixture Bakery".encodeToByteArray()
    private val secrets = memorySecureStore()

    @Test
    fun `seal then open returns the bytes`() {
        val vault = LocalVault.forAccount("account-a", secrets)
        val sealed = vault.seal("sealed", "blob:recent-places", plaintext)
        assertEquals(0x02, sealed[0].toInt())
        assertArrayEquals(plaintext, vault.open("sealed", "blob:recent-places", sealed))
    }

    @Test
    fun `the wrong record, account or a flipped byte fails`() {
        val vault = LocalVault.forAccount("account-a", secrets)
        val sealed = vault.seal("mutations", "m1", plaintext)
        assertNull(vault.open("mutations", "m2", sealed))
        assertNull(vault.open("sealed", "m1", sealed))
        val key = secrets.readBytes(AccountSecrets.vault("account-a"))!!
        assertNull(LocalVault("account-b", key).open("mutations", "m1", sealed))
        assertNull(vault.open("mutations", "m1", sealed.copyOf().also { it[it.size - 1] = (it.last() + 1).toByte() }))
    }

    @Test
    fun `the key is made once per account and a new one can't open old envelopes`() {
        val first = LocalVault.forAccount("account-a", secrets)
        val sealed = first.seal("sealed", "k", plaintext)
        assertArrayEquals(plaintext, LocalVault.forAccount("account-a", secrets).open("sealed", "k", sealed))

        val oldKey = secrets.readBytes(AccountSecrets.vault("account-a"))
        secrets.remove(AccountSecrets.vault("account-a"))
        val replaced = LocalVault.forAccount("account-a", secrets)
        assertNotEquals(oldKey?.toList(), secrets.readBytes(AccountSecrets.vault("account-a"))?.toList())
        assertNull(replaced.open("sealed", "k", sealed))
    }
}
