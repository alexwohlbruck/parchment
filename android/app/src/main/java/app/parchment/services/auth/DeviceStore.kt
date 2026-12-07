package app.parchment.services.auth

import app.parchment.services.storage.SecureStore

/**
 * Session tokens, one per server, in the secure store. The web's `device-store` keeps a single
 * token; here each server URL keeps its own, so switching server never sends one server's session
 * to another.
 */
class DeviceStore(private val store: SecureStore) {
    fun token(server: String): String? = store.read(keyFor(server))

    fun setToken(server: String, token: String) = store.write(keyFor(server), token)

    fun clearToken(server: String) = store.remove(keyFor(server))

    private fun keyFor(server: String) = "session:" + server.trim().trimEnd('/').lowercase()
}
