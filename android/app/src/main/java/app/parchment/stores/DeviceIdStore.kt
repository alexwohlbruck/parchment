package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID

/** The web's `parchment-device-id`: a random id that keys this device's wrap secret. Never cleared. */
class DeviceIdStore(private val storage: PreferenceStorage) {
    @Volatile private var cached: String? = null

    /** Reads or makes the id; prefs must have loaded. */
    fun get(): String = cached ?: (storage.read(KEY) ?: UUID.randomUUID().toString().also { storage.set(KEY, it) }).also { cached = it }

    private companion object {
        val KEY = stringPreferencesKey("parchment-device-id")
    }
}
