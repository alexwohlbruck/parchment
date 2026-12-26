package app.parchment.services.auth

import app.parchment.services.storage.SecureStorage
import app.parchment.services.storage.SecureStore
import app.parchment.services.storage.TokenCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceStoreTest {
    private val storage = MapStorage()
    private val store = DeviceStore(SecureStore(storage, ReversingCipher()))

    @Test
    fun `each server keeps its own session`() {
        store.setToken(PRODUCTION, "prod-token")
        store.setToken(LOCAL, "local-token")

        assertEquals("prod-token", store.token(PRODUCTION))
        assertEquals("local-token", store.token(LOCAL))
        assertNull(store.token("https://other.example.com"))
    }

    @Test
    fun `clearing one server leaves the others signed in`() {
        store.setToken(PRODUCTION, "prod-token")
        store.setToken(LOCAL, "local-token")

        store.clearToken(LOCAL)

        assertNull(store.token(LOCAL))
        assertEquals("prod-token", store.token(PRODUCTION))
    }

    @Test
    fun `the same server written differently is one session`() {
        store.setToken("https://API.parchment.app/", "prod-token")
        assertEquals("prod-token", store.token(PRODUCTION))
    }

    @Test
    fun `tokens are stored encrypted`() {
        store.setToken(PRODUCTION, "prod-token")
        assertFalse(storage.values.values.any { it.contains("prod-token") })
    }

    @Test
    fun `a token that no longer decrypts reads as signed out and is dropped`() {
        storage.values["session:$PRODUCTION"] = "garbage"
        assertNull(store.token(PRODUCTION))
        assertFalse(storage.values.containsKey("session:$PRODUCTION"))
    }

    @Test
    fun `an opened token needs the Keystore only once`() {
        store.setToken(PRODUCTION, "prod-token")
        val later = DeviceStore(SecureStore(storage, ReversingCipher()))
        assertEquals("prod-token", later.token(PRODUCTION))
        storage.values["session:$PRODUCTION"] = "garbage"
        assertEquals("prod-token", later.token(PRODUCTION))
    }

    private class MapStorage : SecureStorage {
        val values = mutableMapOf<String, String>()
        override fun read(key: String) = values[key]
        override fun write(key: String, value: String) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }

    private class ReversingCipher : TokenCipher {
        override fun encrypt(plain: String) = "sealed:" + plain.reversed()
        override fun decrypt(sealed: String) = sealed.removePrefix("sealed:").takeIf { it != sealed }?.reversed()
    }

    private companion object {
        const val PRODUCTION = "https://api.parchment.app"
        const val LOCAL = "http://10.0.2.2:5000"
    }
}
