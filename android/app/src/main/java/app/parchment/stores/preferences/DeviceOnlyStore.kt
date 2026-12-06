package app.parchment.stores.preferences

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.preferences.pathsUnder
import app.parchment.stores.PreferenceStorage
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings this device keeps to itself instead of syncing to the account, named by dot path from
 * the preferences root (`app.map.mapStyle`, `account.unitSystem`). Never synced.
 */
class DeviceOnlyStore(storage: PreferenceStorage) {
    private val stored = storage.json(KEYS, emptyList<String>())
    val keys: StateFlow<List<String>> = stored.flow

    fun isDeviceOnly(path: String) = path in stored.value

    fun setDeviceOnly(path: String, deviceOnly: Boolean) {
        val others = stored.value - path
        stored.value = if (deviceOnly) others + path else others
    }

    fun pathsWithin(prefix: String) = pathsUnder(stored.value, prefix)

    private companion object {
        val KEYS = stringPreferencesKey("device-only-settings")
    }
}
