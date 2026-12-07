package app.parchment.stores.guidance

import androidx.datastore.preferences.core.booleanPreferencesKey
import app.parchment.stores.PreferenceStorage

/** Whether guidance has shown the location prompt, which tells a first refusal from never asking. */
class GuidancePermissionStore(storage: PreferenceStorage) {
    private val asked = storage.persisted(LOCATION_ASKED, read = { it == true }, write = { it })

    var locationAsked: Boolean
        get() = asked.value
        set(value) { asked.value = value }

    private companion object {
        val LOCATION_ASKED = booleanPreferencesKey("guidance-permission-location-asked")
    }
}
