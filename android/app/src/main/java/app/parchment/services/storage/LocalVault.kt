package app.parchment.services.storage

import android.util.Log
import app.parchment.lib.identity.Aad
import app.parchment.lib.identity.CryptoEnvelope
import app.parchment.lib.identity.RandomSource
import java.security.GeneralSecurityException

/**
 * The only way decrypted end-to-end encrypted data reaches the disk. Values are 13's v2 envelope under
 * a random per-account key, bound to their table and key, so a row copied elsewhere fails to open.
 * Deleting the key at sign-out makes every sealed value unreadable at once.
 */
class LocalVault(private val accountId: String, private val key: ByteArray, private val random: RandomSource = RandomSource.Secure) {
    fun seal(table: String, key: String, plaintext: ByteArray): ByteArray =
        CryptoEnvelope.seal(plaintext, this.key, aad(table, key), random)

    /** Null when it won't open; the caller deletes it and treats it as missing. */
    fun open(table: String, key: String, envelope: ByteArray): ByteArray? = try {
        CryptoEnvelope.open(envelope, this.key, aad(table, key))
    } catch (e: GeneralSecurityException) {
        Log.w(TAG, "$table:$key won't open; dropping it")
        null
    }

    private fun aad(table: String, key: String) = Aad(accountId, RECORD_TYPE, "$table:$key", KEY_CONTEXT)

    companion object {
        private const val TAG = "LocalVault"
        const val RECORD_TYPE = "local-vault"
        const val KEY_CONTEXT = "parchment-local-vault-v1"
        private const val KEY_BYTES = 32

        /** This account's vault, making its key the first time the account opens. */
        fun forAccount(accountId: String, secrets: SecureStore, random: RandomSource = RandomSource.Secure): LocalVault {
            val name = AccountSecrets.vault(accountId)
            val key = secrets.readBytes(name)?.takeIf { it.size == KEY_BYTES }
                ?: random.bytes(KEY_BYTES).also { secrets.writeBytes(name, it) }
            return LocalVault(accountId, key, random)
        }
    }
}
