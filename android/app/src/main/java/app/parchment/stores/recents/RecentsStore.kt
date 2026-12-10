package app.parchment.stores.recents

import android.util.Log
import app.parchment.lib.api.NetworkException
import app.parchment.lib.api.OfflineRequestException
import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.recents.RecentSearchKind
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.lib.recents.decodeRecentPlace
import app.parchment.lib.recents.keepingLook
import app.parchment.lib.recents.decodeRecentSearch
import app.parchment.lib.recents.mergeRecents
import app.parchment.lib.recents.recentPlaceIdentity
import app.parchment.lib.recents.recentSearchIdentity
import app.parchment.lib.recents.recordRecent
import app.parchment.lib.recents.toJson
import app.parchment.lib.recents.toRecentPlaceEntry
import app.parchment.services.identity.BlobUnreadableException
import app.parchment.services.identity.PersonalBlobService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.types.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** Where one account's recents live: its personal blob and its sealed local copy. */
interface RecentsBackend {
    /** Null when there's no blob; throws when it can't be read. Null too when this device has no keys. */
    suspend fun load(blobType: String): JsonElement?

    /** Throws when it can't save, including when this device has no keys. */
    suspend fun save(blobType: String, value: JsonElement)
    suspend fun readLocal(key: String): ByteArray?
    fun writeLocal(key: String, bytes: ByteArray)
    val hasKeys: Boolean
}

/**
 * One kind of recents as the web's `createRecentsStore` keeps it: a personal blob `{ version: 1, entries }`, oldest to
 * newest, with a local copy as the account's sealed `blob:<type>` row. Records save [debounceMs] after the last change;
 * a failed save waits for the next change or the app going to the background.
 */
class RecentsList<T>(
    private val blobType: String,
    private val scope: CoroutineScope,
    private val decode: (JsonObject) -> T?,
    private val encode: (T) -> JsonObject,
    private val identityOf: (T) -> String,
    private val debounceMs: Long = SAVE_DEBOUNCE_MS,
    private val log: (String, Throwable) -> Unit = { message, error -> Log.w(TAG, message, error) },
) {
    private var backend: RecentsBackend? = null
    private var hydrated = false
    private var pending = false
    private var saveJob: Job? = null

    /** Oldest to newest, as stored. */
    private val _entries = MutableStateFlow<List<T>>(emptyList())
    val entries: StateFlow<List<T>> = _entries.asStateFlow()

    suspend fun open(backend: RecentsBackend) {
        val local = backend.readLocal(localKey)?.let(::parse).orEmpty()
        this.backend = backend
        hydrated = false
        _entries.value = local
    }

    fun close() {
        saveJob?.cancel()
        backend = null
        hydrated = false
        pending = false
        _entries.value = emptyList()
    }

    /** Once per account per launch: the server's entries, then the local ones, deduped and capped. */
    suspend fun hydrate() {
        val backend = backend ?: return
        if (hydrated || !backend.hasKeys) return
        val loaded = try {
            backend.load(blobType)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is BlobUnreadableException && e !is NetworkException && e !is OfflineRequestException) log("Couldn't load $blobType", e)
            return
        }
        if (backend !== this.backend) return
        val server = ((loaded as? JsonObject)?.get("entries") as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(decode) }.orEmpty()
        _entries.value = mergeRecents(server, _entries.value, identityOf)
        hydrated = true
        writeLocal()
    }

    fun record(item: T) {
        if (backend == null) return
        _entries.value = recordRecent(_entries.value, item, identityOf)
        changed()
    }

    /** Drops the entry with [identity], if this kind holds it; true when it did. */
    fun forget(identity: String): Boolean {
        val kept = _entries.value.filterNot { identityOf(it) == identity }
        if (kept.size == _entries.value.size) return false
        _entries.value = kept
        changed()
        return true
    }

    /** Keeps only the entries [keep] accepts; true when any went. */
    fun retain(keep: (T) -> Boolean): Boolean {
        val kept = _entries.value.filter(keep)
        if (kept.size == _entries.value.size) return false
        _entries.value = kept
        changed()
        return true
    }

    /** Empties the list here and in the local copy, for a blob deleted on the server. */
    fun clear() {
        saveJob?.cancel()
        pending = false
        _entries.value = emptyList()
        writeLocal()
    }

    /** Saves now what a debounce or a failed save left. */
    suspend fun flush() {
        saveJob?.cancel()
        save()
    }

    private suspend fun save() {
        val backend = backend ?: return
        if (!pending || !backend.hasKeys) return
        pending = false
        try {
            backend.save(blobType, blob())
        } catch (e: CancellationException) {
            pending = true
            throw e
        } catch (e: Exception) {
            log("Couldn't save $blobType; it retries on the next change", e)
            if (backend === this.backend) pending = true
        }
    }

    private fun changed() {
        writeLocal()
        pending = true
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(debounceMs)
            save()
        }
    }

    private fun writeLocal() {
        backend?.writeLocal(localKey, blob().toString().toByteArray())
    }

    private fun blob() = JsonObject(mapOf("version" to JsonPrimitive(1), "entries" to JsonArray(_entries.value.map(encode))))

    private fun parse(bytes: ByteArray): List<T>? = runCatching {
        (Json.parseToJsonElement(bytes.decodeToString()).jsonObject["entries"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(decode) }
    }.getOrNull()

    private val localKey get() = "blob:$blobType"

    private companion object {
        const val TAG = "RecentsList"
        const val SAVE_DEBOUNCE_MS = 1_500L
    }
}

/** The web's recents.store.ts: recent places and searches over the personal blob service. */
class RecentsStore(
    scope: CoroutineScope,
    private val blobs: PersonalBlobService,
    private val seed: () -> ByteArray?,
    private val untitled: () -> String,
) : AccountScoped {
    val places = RecentsList("recent-places", scope, ::decodeRecentPlace, { it.toJson() }, ::recentPlaceIdentity)
    val searches = RecentsList("search-history", scope, ::decodeRecentSearch, { it.toJson() }, ::recentSearchIdentity)

    override suspend fun open(account: AccountSession) {
        val backend = AccountBlobBackend(account, blobs, seed)
        places.open(backend)
        searches.open(backend)
    }

    override fun close() {
        places.close()
        searches.close()
    }

    /** The bootstrap step, and again once this device's keys are ready. */
    suspend fun hydrate() {
        places.hydrate()
        searches.hydrate()
    }

    /** `showPlace`: a loaded place, its fallbacks included. */
    fun recordPlace(place: Place) {
        toRecentPlaceEntry(place, untitled())?.let(places::record)
    }

    /** A place-like entry built elsewhere, such as a transit line (`recordTransitRoute`). */
    fun recordEntry(entry: RecentPlaceEntry) = places.record(entry)

    fun recordSearch(entry: RecentSearchEntry) {
        if (entry.query.isNotBlank()) searches.record(entry)
    }

    /** A search the results view ran, keeping the look an earlier record of it had. */
    fun recordCommitted(entry: RecentSearchEntry) {
        val identity = recentSearchIdentity(entry)
        recordSearch(entry.keepingLook(searches.entries.value.lastOrNull { recentSearchIdentity(it) == identity }))
    }

    /** A saved conversation's first question (`recordAskSearch`). */
    fun recordAskSearch(question: String, threadId: String) = recordSearch(
        RecentSearchEntry(query = question, at = System.currentTimeMillis(), kind = RecentSearchKind.ASK, threadId = threadId, iconName = "MessageCircleQuestion"),
    )

    /** `forgetAskSearches`: the one for [threadId], or every Ask question. */
    fun forgetAskSearches(threadId: String? = null) {
        searches.retain { it.kind != RecentSearchKind.ASK || (threadId != null && it.threadId != threadId) }
    }

    /** `forget(identity)`: from whichever kind holds it. */
    fun forget(identity: String) {
        if (!places.forget(identity)) searches.forget(identity)
    }

    suspend fun flush() {
        places.flush()
        searches.flush()
    }

}

/** A personal blob on the account's server, sealed with this device's keys, with the account's sealed local copy. */
class AccountBlobBackend(
    private val session: AccountSession,
    private val blobs: PersonalBlobService,
    private val seed: () -> ByteArray?,
) : RecentsBackend {
    override val hasKeys: Boolean get() = seed() != null

    override suspend fun load(blobType: String): JsonElement? =
        seed()?.let { blobs.load(session.server, session.account.userId, it, blobType) }

    override suspend fun save(blobType: String, value: JsonElement) {
        val seed = seed() ?: error("No identity on this device")
        blobs.save(session.server, session.account.userId, seed, blobType, value)
    }

    override suspend fun readLocal(key: String): ByteArray? = session.sealed.get(key)

    override fun writeLocal(key: String, bytes: ByteArray) = session.persist(key) { session.sealed.put(key, bytes) }
}
