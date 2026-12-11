package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID

/**
 * This device's id for the server's wrap-secret lookup (`getOrCreateDeviceId`): a random UUID made
 * on first use, kept across sign-out and server switches.
 */
class DeviceIdStore(private val storage: PreferenceStorage) {
    private val stored = storage.persisted(DEVICE_ID, read = { it }, write = { it.orEmpty() })

    suspend fun deviceId(): String {
        storage.awaitLoaded()
        return stored.value ?: UUID.randomUUID().toString().also { stored.value = it }
    }

    /** The id once made and loaded, without waiting. */
    val current: String? get() = stored.value

    private companion object {
        val DEVICE_ID = stringPreferencesKey("parchment-device-id")
    }
}
