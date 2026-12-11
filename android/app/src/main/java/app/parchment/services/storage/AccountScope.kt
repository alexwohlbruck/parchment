package app.parchment.services.storage

import android.util.Log
import app.parchment.lib.storage.accountId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A server plus a user id: everything the web forgets at sign-out belongs to one. */
data class Account(val server: String, val userId: String) {
    val id: String = accountId(server, userId)
}

/** An open account: its database and vault, and the [generation] it was opened in. */
class AccountSession(
    val account: Account,
    val database: AccountDatabase,
    val vault: LocalVault,
    val generation: Long,
    private val io: CoroutineScope,
) {
    val server: String get() = account.server
    val sealed = SealedRepository(database.sealed(), vault)
    val documents = DocumentRepository(database.documents())
    val settings: SettingsDao get() = database.settings()

    fun table(spec: RowTableSpec) = RowTable(database, spec)

    /** A cache write in the background; one that fails is logged and dropped, since the next fetch rewrites it. */
    fun persist(what: String, write: suspend () -> Unit) {
        io.launch {
            try {
                write()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't write $what", e)
            }
        }
    }

    private companion object {
        const val TAG = "AccountSession"
    }
}

/** Every store holding account data adopts this, and registers once at app start. */
interface AccountScoped {
    /** Paint from this account's database. */
    suspend fun open(account: AccountSession)

    /** Drop everything in memory. */
    fun close()
}

/** Opens and deletes account databases; a fake in tests. */
interface AccountDatabases {
    fun open(account: Account): AccountDatabase
    fun delete(account: Account)
}

/**
 * The account lifecycle: which account is open, and the registry of [AccountScoped] stores it opens
 * and closes in registration order. Every close bumps [generation], so an answer that arrives after
 * it can tell it belongs to an account that has gone.
 */
class AccountScope(
    private val databases: AccountDatabases,
    private val secrets: SecureStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val scoped = mutableListOf<AccountScoped>()
    private var session: AccountSession? = null
    private val _current = MutableStateFlow<AccountSession?>(null)

    /** The open account, published once every store has opened from it. */
    val current: StateFlow<AccountSession?> = _current.asStateFlow()

    @Volatile var generation = 0L
        private set

    /** The bootstrap list. Called once at app start, so no store can be forgotten at sign-out. */
    fun register(vararg stores: AccountScoped) {
        scoped += stores
    }

    fun isCurrent(generation: Long) = generation == this.generation && session != null

    /** Opens [account], or returns it when it's already the open one. Null when closed before it finished. */
    suspend fun open(account: Account): AccountSession? {
        session?.takeIf { it.account == account }?.let { return it }
        close()
        val generation = generation
        val (database, vault) = withContext(Dispatchers.IO) {
            databases.open(account).also { writeMeta(it, account) } to LocalVault.forAccount(account.id, secrets)
        }
        if (generation != this.generation) {
            database.close()
            return null
        }
        val session = AccountSession(account, database, vault, generation, io)
        this.session = session
        for (store in scoped) {
            if (!isCurrent(generation)) return null
            try {
                store.open(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${store::class.simpleName} couldn't open", e)
            }
        }
        if (!isCurrent(generation)) return null
        _current.value = session
        return session
    }

    /** Closes every store and the database. Nothing is deleted. */
    fun close() {
        bumpGeneration()
        val session = session ?: return
        this.session = null
        _current.value = null
        for (store in scoped) store.close()
        session.database.close()
    }

    fun bumpGeneration() {
        generation += 1
    }

    /** Deletes what belongs to [account]: its secrets (vault key, seed, wrap secret, Mangrove session) and database. */
    suspend fun wipe(account: Account) {
        if (session?.account == account) close()
        AccountSecrets.all(account.id).forEach(secrets::remove)
        withContext(Dispatchers.IO) { databases.delete(account) }
    }

    /** Runs [block] for the open account, dropping its answer when the account closed meanwhile. */
    suspend fun <T> guarded(block: suspend (AccountSession) -> T): T? {
        val session = session ?: return null
        val answer = block(session)
        return answer.takeIf { isCurrent(session.generation) }
    }

    private suspend fun writeMeta(database: AccountDatabase, account: Account) {
        val dao = database.meta()
        if (dao.all().isNotEmpty()) return
        dao.put(
            listOf(
                AccountMetaEntry("account_id", account.id),
                AccountMetaEntry("server", account.server),
                AccountMetaEntry("user_id", account.userId),
                AccountMetaEntry("created_at", clock().toString()),
            ),
        )
    }

    private companion object {
        const val TAG = "AccountScope"
    }
}

class DeviceAccountDatabases(private val context: android.content.Context) : AccountDatabases {
    override fun open(account: Account) = AccountDatabase.open(context, AccountDatabase.file(context, account.id))
    override fun delete(account: Account) = DatabaseFiles.delete(AccountDatabase.file(context, account.id))
}
