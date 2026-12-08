package app.parchment.stores.friends

import android.util.Log
import app.parchment.lib.identity.Handle
import app.parchment.services.friends.FriendsService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.types.Friendship
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The friend list sharing reads, loaded on first use and refetched when a sheet opens. Friends grows it into the full module. */
class FriendsStore(private val service: FriendsService) : AccountScoped {
    private var session: AccountSession? = null
    private var loaded = false

    private val _friends = MutableStateFlow<List<Friendship>>(emptyList())
    val friends: StateFlow<List<Friendship>> = _friends.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
    }

    override fun close() {
        session = null
        loaded = false
        _friends.value = emptyList()
    }

    /** Keeps the last list when the server can't be read. */
    suspend fun refresh() {
        val session = session ?: return
        try {
            val fetched = service.friends(session.server)
            if (session !== this.session) return
            _friends.value = fetched
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't load friends", e)
        }
    }

    suspend fun ensureLoaded() {
        if (!loaded) refresh()
    }

    fun byHandle(handle: String): Friendship? = _friends.value.firstOrNull { Handle.same(it.friendHandle, handle) }

    private companion object {
        const val TAG = "FriendsStore"
    }
}
