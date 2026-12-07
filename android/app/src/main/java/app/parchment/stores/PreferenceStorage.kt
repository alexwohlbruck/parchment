package app.parchment.stores

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** The persisted key-value store that stores read from, like the web's `useStorage`. */
class PreferenceStorage(
    private val dataStore: DataStore<Preferences>,
    val scope: CoroutineScope,
) {
    private val snapshot: StateFlow<Preferences?> =
        dataStore.data.stateIn(scope, SharingStarted.Eagerly, null)

    val isLoaded: Boolean get() = snapshot.value != null

    suspend fun awaitLoaded() {
        snapshot.first { it != null }
    }

    fun <T, R> state(key: Preferences.Key<T>, read: (T?) -> R): StateFlow<R> =
        snapshot.map { read(it?.get(key)) }
            .stateIn(scope, SharingStarted.Eagerly, read(snapshot.value?.get(key)))

    /**
     * A stored value held in memory, so a write is readable at once: [state] catches up with
     * DataStore only asynchronously. Takes the stored value once it loads, unless written first.
     */
    fun <T, R> persisted(key: Preferences.Key<T>, read: (T?) -> R, write: (R) -> T): PersistedState<R> {
        val persisted = PersistedState(read(snapshot.value?.get(key))) { set(key, write(it)) }
        if (!isLoaded) scope.launch {
            val stored = read(snapshot.first { it != null }!![key])
            if (!persisted.written) persisted.adopt(stored)
        }
        return persisted
    }

    /** A JSON value under [key], falling back to [default] when missing or unreadable. */
    inline fun <reified T> json(key: Preferences.Key<String>, default: T): PersistedState<T> {
        val serializer: KSerializer<T> = serializer()
        return persisted(
            key,
            read = { text -> text?.let { runCatching { storedJson.decodeFromString(serializer, it) }.getOrNull() } ?: default },
            write = { storedJson.encodeToString(serializer, it) },
        )
    }

    /** The loaded value under [key], or null before prefs load. */
    fun <T> read(key: Preferences.Key<T>): T? = snapshot.value?.get(key)

    fun <T> set(key: Preferences.Key<T>, value: T) = update { it[key] = value }

    fun update(transform: (MutablePreferences) -> Unit) {
        scope.launch { dataStore.edit(transform) }
    }
}

@PublishedApi
internal val storedJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

class PersistedState<T> internal constructor(initial: T, private val store: (T) -> Unit) {
    private val state = MutableStateFlow(initial)
    val flow: StateFlow<T> = state.asStateFlow()

    internal var written = false
        private set

    var value: T
        get() = state.value
        set(value) {
            written = true
            state.value = value
            store(value)
        }

    internal fun adopt(stored: T) {
        state.value = stored
    }
}
