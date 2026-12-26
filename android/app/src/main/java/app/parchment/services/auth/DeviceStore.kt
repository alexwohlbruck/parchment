package app.parchment.services.auth

import app.parchment.services.storage.SecureStore

/**
 * Session tokens, one per server, in the secure store. The web's `device-store` keeps a single
 * token; here each server URL keeps its own, so switching server never sends one server's session
 * to another.
 */
class DeviceStore(private val store: SecureStore) {
    /** Opened tokens: the Keystore is slow to open one, and every request asks. */
    private val opened = HashMap<String, String>()

    @Synchronized
    fun token(server: String): String? {
        val key = keyFor(server)
        return opened[key] ?: store.read(key)?.also { opened[key] = it }
    }

    @Synchronized
    fun setToken(server: String, token: String) {
        store.write(keyFor(server), token)
        opened[keyFor(server)] = token
    }

    @Synchronized
    fun clearToken(server: String) {
        opened.remove(keyFor(server))
        store.remove(keyFor(server))
    }

    private fun keyFor(server: String) = "session:" + server.trim().trimEnd('/').lowercase()
}
