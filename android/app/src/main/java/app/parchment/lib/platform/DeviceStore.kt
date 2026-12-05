package app.parchment.lib.platform

/** Where encrypted values live; SharedPreferences on device, a map in tests. */
interface SecureStorage {
    fun read(key: String): String?
    fun write(key: String, value: String)
    fun remove(key: String)
}

interface TokenCipher {
    fun encrypt(plain: String): String

    /** Null when the value can't be decrypted, such as after a restore onto a new device. */
    fun decrypt(sealed: String): String?
}

/**
 * Session tokens, one per server, encrypted at rest. The web's `device-store` keeps a
 * single token; here each server URL keeps its own, so switching server never sends one
 * server's session to another.
 */
class DeviceStore(private val storage: SecureStorage, private val cipher: TokenCipher) {
    fun token(server: String): String? {
        val key = keyFor(server)
        val sealed = storage.read(key) ?: return null
        return cipher.decrypt(sealed) ?: run {
            storage.remove(key)
            null
        }
    }

    fun setToken(server: String, token: String) = storage.write(keyFor(server), cipher.encrypt(token))

    fun clearToken(server: String) = storage.remove(keyFor(server))

    private fun keyFor(server: String) = "session:" + server.trim().trimEnd('/').lowercase()
}
