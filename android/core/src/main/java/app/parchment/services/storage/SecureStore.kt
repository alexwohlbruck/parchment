package app.parchment.services.storage

import android.content.Context
import app.parchment.lib.identity.Base64Text

/** Where encrypted values live: private SharedPreferences on device, a map in tests. */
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
 * Secrets, each wrapped by a Keystore key before it reaches [storage]. A value that no longer
 * decrypts reads as missing and is dropped.
 */
class SecureStore(private val storage: SecureStorage, private val cipher: TokenCipher) {
    fun read(key: String): String? {
        val sealed = storage.read(key) ?: return null
        return cipher.decrypt(sealed) ?: run {
            storage.remove(key)
            null
        }
    }

    fun write(key: String, value: String) = storage.write(key, cipher.encrypt(value))

    fun remove(key: String) = storage.remove(key)

    fun readBytes(key: String): ByteArray? = read(key)?.let { runCatching { Base64Text.decode(it) }.getOrNull() }

    fun writeBytes(key: String, value: ByteArray) = write(key, Base64Text.encode(value))

    companion object {
        /** Session tokens: the file and alias the app has always used, so nobody is signed out. */
        fun sessions(context: Context) = keystoreBacked(context, file = "sessions", alias = "parchment-session")

        /** Account secrets: vault keys, the seed and its wrap secret, the Mangrove session. */
        fun secrets(context: Context) = keystoreBacked(context, file = "secrets", alias = "parchment-secrets")

        private fun keystoreBacked(context: Context, file: String, alias: String) = SecureStore(
            SharedPreferencesStorage(context.getSharedPreferences(file, Context.MODE_PRIVATE)),
            KeystoreCipher(alias),
        )
    }
}

/** Keys in the `secrets` store. Each belongs to one account and is deleted at its sign-out. */
object AccountSecrets {
    fun vault(accountId: String) = "vault:$accountId"
    fun seed(accountId: String) = "seed:$accountId"
    fun wrapSecret(accountId: String) = "wrap-secret:$accountId"
    fun mangrove(accountId: String) = "mangrove:$accountId"

    fun all(accountId: String) = listOf(vault(accountId), seed(accountId), wrapSecret(accountId), mangrove(accountId))
}
