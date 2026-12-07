package app.parchment.services.identity

import app.parchment.services.storage.Account
import app.parchment.services.storage.AccountSecrets
import app.parchment.services.storage.SecureStorage
import app.parchment.services.storage.SecureStore
import app.parchment.services.storage.TokenCipher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedStorageTest {
    private val values = mutableMapOf<String, String>()
    private val secrets = SecureStore(
        object : SecureStorage {
            override fun read(key: String) = values[key]
            override fun write(key: String, value: String) {
                values[key] = value
            }
            override fun remove(key: String) {
                values.remove(key)
            }
        },
        object : TokenCipher {
            override fun encrypt(plain: String) = plain
            override fun decrypt(sealed: String) = sealed
        },
    )
    private var serverSecret = ByteArray(32) { 1 }
    private val fetches = mutableListOf<String>()
    private val storage = SeedStorage(secrets, { "device-1234" }) { server, device ->
        fetches += "$server $device"
        serverSecret
    }
    private val account = Account("http://localhost:5000", "user-1")
    private val seed = ByteArray(32) { it.toByte() }

    @Test
    fun `the seed opens offline from the stored secret`() = runBlocking {
        storage.store(account, seed)
        fetches.clear()
        assertArrayEquals(seed, storage.load(account))
        assertTrue(fetches.isEmpty())
        assertFalse(values.values.any { it.contains(java.util.Base64.getEncoder().encodeToString(seed)) })
    }

    @Test
    fun `a rotated wrap secret revokes the seed`() = runBlocking {
        storage.store(account, seed)
        assertFalse(storage.checkRevocation(account))
        serverSecret = ByteArray(32) { 2 }
        assertTrue(storage.checkRevocation(account))
        assertNull(storage.load(account))
        assertNull(values[AccountSecrets.seed(account.id)])
        assertNull(values[AccountSecrets.wrapSecret(account.id)])
    }

    @Test
    fun `an envelope that won't open is deleted`() = runBlocking {
        storage.store(account, seed)
        secrets.writeBytes(AccountSecrets.wrapSecret(account.id), ByteArray(32) { 9 })
        assertNull(storage.load(account))
        assertNull(values[AccountSecrets.seed(account.id)])
    }

    @Test
    fun `accounts never read each other's seed`() = runBlocking {
        storage.store(account, seed)
        assertNull(storage.load(Account("http://localhost:5000", "user-2")))
    }
}
