package app.parchment.services.identity

import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.SeedWrap
import app.parchment.services.storage.Account
import app.parchment.services.storage.AccountSecrets
import app.parchment.services.storage.SecureStore
import java.security.GeneralSecurityException

/**
 * The web's key-storage.ts for the apps: the seed as a v2 envelope under the server's per-device wrap
 * secret, with a copy of that secret beside it in the secure store so the seed opens offline. An
 * online launch re-fetches the secret, and a changed one ("Sign out other devices") deletes both.
 */
class SeedStorage(
    private val secrets: SecureStore,
    private val deviceId: suspend () -> String,
    private val fetchWrapSecret: suspend (server: String, deviceId: String) -> ByteArray,
) {
    /** The stored seed, or null; an envelope that won't open is deleted. */
    suspend fun load(account: Account): ByteArray? {
        val envelope = secrets.readBytes(AccountSecrets.seed(account.id)) ?: return null
        val secret = secrets.readBytes(AccountSecrets.wrapSecret(account.id)) ?: return null.also { clear(account) }
        return try {
            SeedWrap.open(envelope, secret, deviceId())
        } catch (_: GeneralSecurityException) {
            clear(account)
            null
        }
    }

    /** Needs the network for the wrap secret. */
    suspend fun store(account: Account, seed: ByteArray) {
        val secret = fetchWrapSecret(account.server, deviceId())
        secrets.writeBytes(AccountSecrets.wrapSecret(account.id), secret)
        secrets.writeBytes(AccountSecrets.seed(account.id), SeedWrap.seal(seed, secret, deviceId()))
    }

    /** True when the server's secret changed, so the stored seed was revoked and is now deleted. */
    suspend fun checkRevocation(account: Account): Boolean {
        val stored = secrets.read(AccountSecrets.wrapSecret(account.id)) ?: return false
        val current = Base64Text.encode(fetchWrapSecret(account.server, deviceId()))
        if (current == stored) return false
        clear(account)
        return true
    }

    fun clear(account: Account) {
        secrets.remove(AccountSecrets.seed(account.id))
        secrets.remove(AccountSecrets.wrapSecret(account.id))
    }
}
