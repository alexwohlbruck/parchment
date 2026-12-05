package app.parchment.stores

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

    fun <T> set(key: Preferences.Key<T>, value: T) = update { it[key] = value }

    fun update(transform: (MutablePreferences) -> Unit) {
        scope.launch { dataStore.edit(transform) }
    }
}
