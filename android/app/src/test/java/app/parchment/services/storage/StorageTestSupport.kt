package app.parchment.services.storage

import android.content.Context
import org.robolectric.RuntimeEnvironment

internal val context: Context get() = RuntimeEnvironment.getApplication()

/** Secrets in memory, stored as-is: the Keystore isn't available off device. */
internal class MemorySecrets : SecureStorage {
    val values = mutableMapOf<String, String>()
    override fun read(key: String) = values[key]
    override fun write(key: String, value: String) {
        values[key] = value
    }
    override fun remove(key: String) {
        values.remove(key)
    }
}

internal object PlainCipher : TokenCipher {
    override fun encrypt(plain: String) = plain
    override fun decrypt(sealed: String) = sealed
}

internal fun memorySecureStore(storage: MemorySecrets = MemorySecrets()) = SecureStore(storage, PlainCipher)

/** Real account databases in the test app's databases directory, queries allowed on the test thread. */
internal class TestAccountDatabases : AccountDatabases {
    override fun open(account: Account): AccountDatabase = AccountDatabase.open(context, AccountDatabase.file(context, account.id))
    override fun delete(account: Account) = DatabaseFiles.delete(AccountDatabase.file(context, account.id))
}
