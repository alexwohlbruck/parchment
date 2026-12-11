package app.parchment.stores.ask

import app.parchment.lib.ask.ASK_THREADS_BLOB
import app.parchment.lib.ask.isThreadExpired
import app.parchment.lib.ask.savedThread
import app.parchment.services.identity.PersonalBlobService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.stores.recents.AccountBlobBackend
import app.parchment.stores.recents.RecentsList
import app.parchment.stores.recents.RecentsStore
import app.parchment.types.AskExchange
import app.parchment.types.AskPreferences
import app.parchment.types.AskThread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * `ask-history.service.ts`: saved conversations, end-to-end encrypted on the account as the `ask-threads` personal blob,
 * kept as recents are (`{ version, entries }`, oldest first, at most 100).
 */
class AskHistoryStore(
    scope: CoroutineScope,
    private val blobs: PersonalBlobService,
    private val seed: () -> ByteArray?,
    private val recents: RecentsStore,
    private val preferences: () -> AskPreferences,
    private val now: () -> Long = System::currentTimeMillis,
) : AccountScoped {
    private val list = RecentsList(ASK_THREADS_BLOB, scope, { row -> AskThread(row).takeIf { it.id.isNotEmpty() } }, { it.row }, { it.id })
    private var session: AccountSession? = null

    val entries: StateFlow<List<AskThread>> = list.entries

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
        list.open(AccountBlobBackend(account, blobs, seed))
    }

    override fun close() {
        session = null
        list.close()
        _loaded.value = false
    }

    fun thread(id: String): AskThread? = list.entries.value.firstOrNull { it.id == id }

    /** Home and Settings → Ask: the account's list merged with what was saved here first, expired threads dropped. */
    suspend fun load() {
        list.hydrate()
        expire()
        _loaded.value = true
    }

    /** Saves the open conversation after an answer, when history is on. */
    fun record(threadId: String?, createdAt: Long, exchanges: List<AskExchange>) {
        if (threadId == null || !preferences().saveHistory) return
        val thread = savedThread(threadId, createdAt, exchanges, now()) ?: return
        val first = thread(threadId) == null
        list.record(thread)
        if (first) recents.recordAskSearch(thread.title, thread.id)
        expire()
    }

    fun remove(id: String) {
        list.forget(id)
        recents.forgetAskSearches(id)
    }

    suspend fun clear() {
        list.clear()
        recents.forgetAskSearches()
        val server = session?.server ?: return
        try {
            blobs.delete(server, ASK_THREADS_BLOB)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private fun expire() {
        val keepDays = preferences().keepDays
        list.retain { !isThreadExpired(it, keepDays, now()) }
    }
}
