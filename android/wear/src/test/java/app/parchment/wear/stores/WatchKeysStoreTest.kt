package app.parchment.wear.stores

import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.watch.WatchKeyBundle
import app.parchment.lib.watch.WatchKeyVault
import app.parchment.lib.watch.WatchKeyWipe
import app.parchment.lib.watch.WatchKeys
import app.parchment.lib.watch.WatchSecrets
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchKeysStoreTest {
    private class Secrets : WatchSecrets {
        val items = mutableMapOf<String, String>()
        override fun read(key: String) = items[key]
        override fun write(key: String, value: String) { items[key] = value }
        override fun remove(key: String) { items.remove(key) }
    }

    private val seed = ByteArray(32) { it.toByte() }

    private fun storeWithKeys(secrets: Secrets, announced: MutableList<Unit>): WatchKeysStore {
        val vault = WatchKeyVault(secrets, { true })
        val keys = KeyDerivation.allKeys(seed)
        val bundle = WatchKeyBundle.fromSeed(seed, "me", "me@parchment.test", emptyList(), emptyList(), 1)
        vault.store(WatchKeys.seal(bundle, vault.linkPublicKey()!!, "watch", keys.signing.privateKey), "watch", keys.signing.publicKey, keys.encryption.publicKey)
        return WatchKeysStore(vault, ApiClient("http://127.0.0.1:9", "test") { null }, { false }, { "watch" }) { announced += Unit }
    }

    @Test fun `signing out wipes the keys and the link key without asking for new ones`() = runTest {
        val secrets = Secrets()
        val announced = mutableListOf<Unit>()
        val store = storeWithKeys(secrets, announced)
        store.wipe(WatchKeyWipe.signedOut)
        assertNull(store.keys.value)
        assertEquals(emptyMap<String, String>(), secrets.items)
        assertEquals(0, announced.size)
    }

    @Test fun `turning it off, a rotation or unpairing wipes and announces a fresh link key`() = runTest {
        for (reason in listOf(WatchKeyWipe.turnedOff, WatchKeyWipe.keysRotated, WatchKeyWipe.unpaired)) {
            val announced = mutableListOf<Unit>()
            val store = storeWithKeys(Secrets(), announced)
            store.wipe(reason)
            assertNull(store.keys.value)
            assertEquals(1, announced.size)
        }
    }
}
