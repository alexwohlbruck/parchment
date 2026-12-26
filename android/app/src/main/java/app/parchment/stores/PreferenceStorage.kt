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
        val persisted = PersistedState(read(snapshot.value?.get(key)), loaded = isLoaded) { set(key, write(it)) }
        if (!isLoaded) scope.launch { persisted.adopt(read(snapshot.first { it != null }!![key])) }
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

class PersistedState<T> internal constructor(initial: T, loaded: Boolean, private val store: (T) -> Unit) {
    private val state = MutableStateFlow(initial)
    val flow: StateFlow<T> = state.asStateFlow()

    private val settled = MutableStateFlow(loaded)

    /** Returns once the stored value is in [flow], or was replaced. */
    suspend fun awaitLoaded() {
        settled.first { it }
    }

    private var replaced = false

    /** Changes made before the stored value loaded, replayed onto it so they don't reset what they didn't touch. */
    private var early: MutableList<(T) -> T>? = if (loaded) null else mutableListOf()

    var value: T
        get() = state.value
        set(value) {
            replaced = true
            write(value)
        }

    /** Changes part of the value; before it loads, the change also applies to the stored value once it does. */
    fun update(change: (T) -> T) {
        early?.add(change)
        write(change(state.value))
    }

    internal fun adopt(stored: T) {
        val changes = early ?: return
        early = null
        when {
            replaced -> Unit
            changes.isEmpty() -> state.value = stored
            else -> write(changes.fold(stored) { value, change -> change(value) })
        }
        settled.value = true
    }

    private fun write(value: T) {
        state.value = value
        store(value)
    }
}
