package app.parchment.wear.services.library

import android.util.Log
import app.parchment.lib.api.ApiClient
import app.parchment.lib.i18n.Translate
import app.parchment.lib.watch.WatchAccount
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.User
import app.parchment.wear.lib.library.ServerLibrary
import app.parchment.wear.lib.library.SyncedPreferences
import app.parchment.wear.lib.library.WatchCollection
import app.parchment.wear.lib.library.serverLibrary
import app.parchment.wear.lib.library.watchCollections
import app.parchment.wear.stores.WatchStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable

/** The watch's own Library (31j): plaintext places, settings and the account, with its session, no phone needed. */
class WatchLibraryService(
    private val api: ApiClient,
    private val store: WatchStore,
    private val translate: Translate,
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Serializable
    private data class Current(val user: User)

    /** Refetches when [maxAgeMs] has passed since the last fetch; a failure keeps the last rows. */
    suspend fun refresh(maxAgeMs: Long = 0): ServerLibrary? {
        val last = store.server.value
        if (last != null && now() - last.fetchedAt < maxAgeMs) return last
        val library = runCatching { fetch() }.getOrNull() ?: return last
        store.setServer(library)
        return library
    }

    private suspend fun fetch(): ServerLibrary = coroutineScope {
        val current = async { api.get<Current>("/auth/sessions/current", timeoutMs = TIMEOUT_MS) }
        val frequents = async { api.get<List<Bookmark>>("/library/bookmarks/frequents", timeoutMs = TIMEOUT_MS) }
        val bookmarks = async { api.get<List<Bookmark>>("/library/bookmarks", timeoutMs = TIMEOUT_MS) }
        val preferences = async { runCatching { api.get<SyncedPreferences>("/users/me/preferences", timeoutMs = TIMEOUT_MS) }.getOrNull() }
        val collections = async { runCatching { collections(bookmarks.await()) }.onFailure { Log.w(TAG, "Couldn't fetch collections", it) }.getOrNull() }
        val user = current.await().user
        serverLibrary(
            WatchAccount(handle = user.alias ?: user.email, displayName = user.name),
            frequents.await(), bookmarks.await(), preferences.await(), { translate(it) }, now(),
            collections.await() ?: store.server.value?.collections.orEmpty(),
        )
    }

    /** The user's collections and those shared with them (31o); a shared one's places come from its own page. */
    private suspend fun collections(bookmarks: List<Bookmark>): List<WatchCollection> = coroutineScope {
        val owned = async { api.get<List<Collection>>("/library/collections", timeoutMs = TIMEOUT_MS) }
        val shared = runCatching { api.get<List<Collection>>("/library/collections/shared-with-me", timeoutMs = TIMEOUT_MS) }.getOrDefault(emptyList())
            .filter { !it.isPrivate && it.archivedAt == null }
            .take(MAX_SHARED)
        val sharedPlaces = shared.map { collection ->
            async { collection.id to runCatching { api.get<Collection>("/library/collections/${collection.id}", timeoutMs = TIMEOUT_MS).bookmarks.orEmpty() }.getOrDefault(emptyList()) }
        }.awaitAll().toMap()
        watchCollections(owned.await(), shared, bookmarks, sharedPlaces)
    }

    companion object {
        /** The glance worker's cadence for the Library; opening the app always refetches. */
        const val GLANCE_MAX_AGE_MS = 6 * 60 * 60_000L
        private const val TIMEOUT_MS = 10_000L
        private const val MAX_SHARED = 10
        private const val TAG = "WatchLibrary"
    }
}
